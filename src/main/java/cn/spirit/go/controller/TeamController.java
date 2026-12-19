package cn.spirit.go.controller;

import cn.spirit.go.common.RestContext;
import cn.spirit.go.common.enums.RestStatus;
import cn.spirit.go.common.enums.UploadBucket;
import cn.spirit.go.common.util.StringUtils;
import cn.spirit.go.dao.TeamDao;
import cn.spirit.go.service.sys.FileStorageSystem;
import cn.spirit.go.web.SessionStore;
import cn.spirit.go.web.config.AppContext;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.FileUpload;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TeamController {

    private static final Logger log = LoggerFactory.getLogger(TeamController.class);

    private final TeamDao teamDao = AppContext.getBean(TeamDao.class);

    private final FileStorageSystem fileSystem = AppContext.getBean(FileStorageSystem.class);

    public TeamController(Router router, SessionStore sessionHandle) {
        router.post("/api/team/create").handler(sessionHandle::handle).handler(this::createTeam);
        router.post("/api/team/join").handler(sessionHandle::handle).handler(this::joinTeam);
    }

    /**
     * 创建战队
     * 战队名称、头像、简介
     */
    public void createTeam(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();

        String name = StringUtils.dispelBlankAll(body.getString("name"));
        String bio = body.getString("bio");
        if (StringUtils.isBlank(name) || name.length() > 8 || (StringUtils.isNotEmpty(bio) && bio.length() > 30)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        if (ctx.fileUploads().isEmpty()) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        FileUpload file = ctx.fileUploads().iterator().next();

        if (!FileStorageSystem.verifyAvatar(file)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        fileSystem.upload(UploadBucket.team_logo, file).compose(filename -> {
            JsonObject team = new JsonObject();
            team.put("name", name);
            team.put("bio", bio);
            team.put("logo", filename);
            team.put("createdAt", (int) (System.currentTimeMillis() / 1000));
            team.put("createdBy", SessionStore.uid(ctx));
            team.put("rating", 0);
            team.put("members", JsonArray.of());
            return teamDao.insert(team);
        }).onSuccess(res -> RestContext.success(ctx)).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }


    /**
     * 加入战队
     */
    public void joinTeam(RoutingContext ctx) {
        String uid = SessionStore.uid(ctx);
        JsonObject body = ctx.body().asJsonObject();
        String teamId = body.getString("teamId");
        if (StringUtils.isBlank(teamId)) {
            RestContext.fail(ctx, HttpResponseStatus.BAD_REQUEST);
            return;
        }

        teamDao.exist(teamId).onSuccess(exist -> {
           if (exist) {
               teamDao.inTeam(uid).onSuccess(re -> {
                   if (re) {
                       // 已经在某个战队中了
                       RestContext.fail(ctx, RestStatus.TEAM_JOIN_IN_FAILED);
                   } else {
                       teamDao.join(uid, teamId).onSuccess(re1 -> {
                           RestContext.fail(ctx);
                       }).onFailure(e -> {
                           log.error(e.getMessage(), e.getCause());
                           RestContext.fail(ctx);
                       });
                   }
               }).onFailure(e -> {
                   log.error(e.getMessage(), e.getCause());
                   RestContext.fail(ctx);
               });
           } else {
               RestContext.fail(ctx, RestStatus.TEAM_JOIN_EXIST_FAILED);
           }
        }).onFailure(e -> {
            log.error(e.getMessage(), e.getCause());
            RestContext.fail(ctx);
        });
    }

}
