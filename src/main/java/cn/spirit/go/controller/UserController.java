package cn.spirit.go.controller;

import cn.spirit.go.common.RedisConstant;
import cn.spirit.go.common.RestContext;
import cn.spirit.go.common.enums.GameWinner;
import cn.spirit.go.common.enums.RestStatus;
import cn.spirit.go.common.enums.UploadBucket;
import cn.spirit.go.common.util.*;
import cn.spirit.go.dao.GameDao;
import cn.spirit.go.dao.UserDao;
import cn.spirit.go.dao.UserStatisticsDao;
import cn.spirit.go.model.UserStatistics;
import cn.spirit.go.service.db.MongoStream;
import cn.spirit.go.service.sys.FileStorageSystem;
import cn.spirit.go.service.sys.MailSystem;
import cn.spirit.go.web.SessionStore;
import cn.spirit.go.web.UserSession;
import cn.spirit.go.web.config.AppContext;
import com.mongodb.client.model.Filters;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.Future;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.FileUpload;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;

public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final UserDao userDao = AppContext.getBean(UserDao.class);

    private final GameDao gameDao = AppContext.getBean(GameDao.class);

    private final UserStatisticsDao userStatisticsDao = AppContext.getBean(UserStatisticsDao.class);

    private final FileStorageSystem fileSystem = AppContext.getBean(FileStorageSystem.class);

    private final MailSystem mailSystem = AppContext.getBean(MailSystem.class);

    public UserController(Router router, SessionStore sessionHandle) {
        router.post("/api/user/info").handler(sessionHandle::handle).handler(this::info);
        router.post("/api/user/profile/:username").handler(sessionHandle::handle).handler(this::profile);
        router.post("/api/user/history").handler(sessionHandle::handle).handler(this::history);

        router.post("/api/account/edit").handler(sessionHandle::handle).handler(this::updateInfo);
        router.post("/api/account/password").handler(sessionHandle::handle).handler(this::updatePassword);
        router.post("/api/account/send/code").handler(sessionHandle::handle).handler(this::sendUpdateEmailCode);
        router.post("/api/account/email").handler(sessionHandle::handle).handler(this::updateEmail);
    }

    /**
     * 自己的用户资料
     */
    public void info(RoutingContext ctx) {
        userDao.findOneById(SessionStore.uid(ctx), MongoStream.fields("username", "nickname", "avatar", "email", "status", "rating"))
                .onSuccess(user -> RestContext.success(ctx, user))
                .onFailure(e -> {
                    log.error(e.getMessage(), e.getCause());
                    RestContext.fail(ctx);
                });
    }

    /**
     * 个人资料统计数据
     */
    public void profile(RoutingContext ctx) {
        String username = ctx.pathParam("username");
        if (!RegexUtils.matches(username, RegexUtils.USERNAME)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }
        userDao.findOneByUsername(username, MongoStream.fields(false, "nickname", "avatar", "status", "rating")).onSuccess(user -> {
            if (null == user) {
                RestContext.fail(ctx, HttpResponseStatus.NOT_FOUND);
                return;
            }
            user.put("username", username);
            String uid = user.getString(MongoStream.ID_KEY);
            // 参与的对局
            Bson gameQuery = Filters.or(Filters.eq("whiteUid", uid), Filters.eq("blackUid", uid));
            // 胜场
            Bson winQuery = Filters.or(
                    Filters.and(Filters.eq("whiteUid", uid), Filters.eq("winner", GameWinner.WHITE.name())),
                    Filters.and(Filters.eq("blackUid", uid), Filters.eq("winner", GameWinner.BLACK.name()))
            );
            gameDao.count(gameQuery).compose(count -> gameDao.count(winQuery).map(wins -> {
                // 游戏场次
                user.put("count", count);
                // 胜场数量
                user.put("wins", wins);
                return wins;
            })).onSuccess(wins -> {
                // 游戏时长
                user.put("time", 0);
                user.remove(MongoStream.ID_KEY);
                userStatisticsDao.findOneById(uid).onSuccess(userStatistics -> {
                    user.put("time", userStatistics.onlineTime);
                    RestContext.success(ctx, user);
                }).onFailure(throwable -> {
                    log.error(throwable.getMessage(), throwable);
                    RestContext.success(ctx, user);
                });
            }).onFailure(e -> {
                log.error(e.getMessage(), e.getCause());
                RestContext.fail(ctx);
            });
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }

    /**
     * 查询用户的历史对局
     */
    public void history(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        String username = body.getString("username");
        Integer page = body.getInteger("page", 0);
        if (!RegexUtils.matches(username, RegexUtils.USERNAME)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        // 查询这个用户
        userDao.findOneByUsername(username, MongoStream.fields(false,"username", "nickname", "rating")).compose(user -> {
            if (null == user) {
                return Future.failedFuture("not found user");
            }
            String uid = user.getString(MongoStream.ID_KEY);
            // 查询这个用户的历史对局
            Bson query = Filters.or(Filters.eq("whiteUid", uid), Filters.eq("blackUid", uid));
            JsonObject fields = MongoStream.exclude(MongoStream.ID_KEY, "board", "steps");
            return gameDao.findPage(query, fields, Math.max(0, page)).map(games -> JsonObject.of("games", games, "user", user));
        }).compose(res -> {
            JsonArray games = res.getJsonArray("games");

            if (games.isEmpty()) {
                return Future.succeededFuture(Collections.emptyList());
            }

            JsonObject user = res.getJsonObject("user");
            Set<String> uids = new HashSet<>();
            String uid = user.getString(MongoStream.ID_KEY);

            for (int i = 0; i < games.size(); i++) {
                JsonObject game = games.getJsonObject(i);
                if (!uid.equals(game.getString("whiteUid"))) {
                    uids.add(game.getString("whiteUid"));
                }
                if (!uid.equals(game.getString("blackUid"))) {
                    uids.add(game.getString("blackUid"));
                }
            }

            Map<String, JsonObject> userMap = new HashMap<>();
            userMap.put(uid, user);

            return userDao.findAllByUids(uids, MongoStream.fields(false, "username", "nickname", "rating")).compose(users -> {
                for (JsonObject u : users) {
                    userMap.put(u.getString(MongoStream.ID_KEY), u);
                }
                for (int i = 0; i < games.size(); i++) {
                    JsonObject game = games.getJsonObject(i);
                    JsonObject wu = userMap.get(game.getString("whiteUid"));
                    wu.remove(MongoStream.ID_KEY);
                    game.put("wu", wu);
                    JsonObject bu = userMap.get(game.getString("blackUid"));
                    bu.remove(MongoStream.ID_KEY);
                    game.put("bu", bu);
                }
                return Future.succeededFuture(games);
            });
        }).onSuccess(games -> {
            RestContext.success(ctx, games);
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }

    /**
     * 修改个人信息 昵称、头像、
     */
    public void updateInfo(RoutingContext ctx) {
        String nickname = ctx.request().getParam("nickname");
        if (StringUtils.isBlank(nickname) || nickname.contains(" ")) {
            // 不能有空格
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        if (!ctx.fileUploads().isEmpty()) {
            FileUpload file = ctx.fileUploads().iterator().next();
            String contentType = file.contentType();
            if (contentType == null || !contentType.startsWith("image/")) {
                // 不是图片类型
                RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }
            if (file.size() > 1024 * 200) {
                // 大于200KB
                RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }
            BufferedImage image;
            try {
                image = ImageIO.read(new File(file.uploadedFileName()));
            } catch (IOException e) {
                RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }
            if (image == null) {
                RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }
            if (image.getWidth() != image.getHeight()) {
                // 不是正方形图片
                RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }
            String uid = SessionStore.uid(ctx);
            fileSystem.upload(UploadBucket.avatar, file)
                    .compose(filename -> userDao.findOneById(uid, MongoStream.fields("avatar")).compose(u -> {
                        String avatar = u.getString("avatar");
                        if (StringUtils.isNotBlank(avatar)) {
                            fileSystem.delete(UploadBucket.avatar, avatar);
                        }
                        return Future.succeededFuture(filename);
                    }))
                    .compose(filename -> userDao.updateAvatarAndNickname(uid, filename, nickname))
                    .onSuccess(res -> RestContext.success(ctx))
                    .onFailure(e -> {
                        log.error(e.getMessage(), e.getCause());
                        RestContext.fail(ctx);
                    });
        } else {
            // 只修改昵称
            userDao.updateAvatarAndNickname(SessionStore.uid(ctx), null, nickname)
                    .onSuccess(res -> RestContext.success(ctx))
                    .onFailure(e -> {
                        log.error(e.getMessage(), e.getCause());
                        RestContext.fail(ctx);
                    });

        }

    }

    /**
     * 修改邮箱
     * @param ctx 新邮箱、邮箱验证码、密码
     */
    public void updateEmail(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        String password = body.getString("password");
        String code = body.getString("code");
        String email = body.getString("email");

        if (!RegexUtils.matches(password, RegexUtils.PASSWORD) ||
                !RegexUtils.matches(email, RegexUtils.EMAIL) ||
                !RegexUtils.matches(code, RegexUtils.CODE)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        userDao.existsEmail(email).onSuccess(isExists -> {
            if (isExists) {
                RestContext.fail(ctx, RestStatus.EMAIL_IS_EXIST);
            } else {
                UserSession session = SessionStore.sessionUser(ctx);
                String key = RedisConstant.AUTH_CODE_EMAIL + email;

                userDao.findOneById(session.uid, MongoStream.fields("password")).onSuccess(user -> {
                    if (!SecurityUtils.matchesBCrypt(password, user.getString("password"))) {
                        RestContext.fail(ctx, RestStatus.PASSWORD_FAIL);
                    } else {
                        AppContext.REDIS.get(key).onSuccess(v -> {
                            if (null == v) {
                                RestContext.fail(ctx, RestStatus.CODE_INVALID);
                            } else {
                                if (code.equals(v.toString())) {
                                    userDao.updateEmail(session.uid, email).onSuccess(count -> {
                                        RestContext.success(ctx);
                                        AppContext.REDIS.del(List.of(key));
                                    }).onFailure(e -> {
                                        log.error(e.getMessage(), e.getCause());
                                        RestContext.fail(ctx);
                                    });
                                } else {
                                    RestContext.fail(ctx, RestStatus.CODE_ERROR);
                                }
                            }
                        }).onFailure(e -> RestContext.fail(ctx, RestStatus.CODE_INVALID));
                    }
                }).onFailure(e -> {
                    log.error(e.getMessage(), e.getCause());
                    RestContext.fail(ctx);
                });
            }
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });

    }

    /**
     * 发生修改邮箱的验证码
     */
    public void sendUpdateEmailCode(RoutingContext ctx) {
        JsonObject auth = ctx.body().asJsonObject();
        String email = auth.getString("email");
        if (!RegexUtils.matches(email, RegexUtils.EMAIL)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }
        userDao.existsEmail(email).onSuccess(isExists -> {
            if (isExists) {
                RestContext.fail(ctx, RestStatus.EMAIL_IS_EXIST);
            } else {
                String code = RandomUtils.getRandom(5, true);
                AppContext.REDIS.set(Arrays.asList(RedisConstant.AUTH_CODE_EMAIL + email, code, "EX", RedisConstant.CODE_EXPIRE)).onSuccess(v -> {
                    RestContext.success(ctx);
                    mailSystem.send("修改邮箱验证码", email, code, false);
                }).onFailure(e -> {
                    log.error(e.getMessage(), e.getCause());
                    RestContext.fail(ctx);
                });
            }
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }

    /**
     * 修改密码
     * @param ctx 旧密码、新密码
     */
    public void updatePassword(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        String oldPassword = body.getString("oldPassword");
        String newPassword = body.getString("newPassword");
        String confirmPassword = body.getString("confirmPassword");

        if (!RegexUtils.matches(oldPassword, RegexUtils.PASSWORD) ||
                !RegexUtils.matches(newPassword, RegexUtils.PASSWORD) ||
                !RegexUtils.matches(confirmPassword, RegexUtils.PASSWORD) ||
                !confirmPassword.equals(newPassword) || newPassword.equals(oldPassword)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }
        UserSession session = SessionStore.sessionUser(ctx);
        userDao.findOneById(session.uid,  MongoStream.fields("password")).onSuccess(user -> {
            if (!SecurityUtils.matchesBCrypt(oldPassword, user.getString("password"))) {
                RestContext.fail(ctx, RestStatus.PASSWORD_FAIL);
            } else {
                userDao.updatePassword(session.uid, SecurityUtils.bCrypt(newPassword)).onSuccess(count -> {
                    RestContext.success(ctx);
                }).onFailure(e -> {
                    log.error(e.getMessage(), e.getCause());
                    RestContext.fail(ctx);
                });
            }
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }
}
