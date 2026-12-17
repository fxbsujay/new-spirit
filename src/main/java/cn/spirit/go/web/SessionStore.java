package cn.spirit.go.web;

import cn.spirit.go.common.RestContext;
import cn.spirit.go.common.util.StringUtils;
import cn.spirit.go.web.config.AppContext;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.Future;
import io.vertx.core.http.Cookie;
import io.vertx.ext.web.RoutingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.Arrays;
import java.util.List;

public class SessionStore {

    /**
     * Redis session key
     */
    private static final String AUTH_SESSION = "AUTH:SESSION:";

    /**
     * Request cookie key
     */
    private static final String SESSION_COOKIE_NAME = "sid";

    /**
     * session
     */
    private static final String SESSION_USER = "session";

    /**
     * Session Redis 过期时间 2 周
     */
    private static final long AUTH_SESSION_EXPIRE = 1209600;

    private static final Logger log = LoggerFactory.getLogger(SessionStore.class);

    public void handle(RoutingContext ctx) {
        handle(ctx, true);
    }

    /**
     * 身份验证
     * @param ctx       路由上下文
     * @param isLogged  是否必须是登录用户
     */
    public void handle(RoutingContext ctx, Boolean isLogged) {
        validate(ctx).onSuccess(u -> {
            if (u.visitor) {
                if (isLogged) {
                    RestContext.fail(ctx, HttpResponseStatus.UNAUTHORIZED);
                    return;
                }
            } else {
                // 重置Session的失效时间
                refreshSession(u.sId);
            }
            // 重置Cookie的失效时间
            setSessionCookie(ctx, u.sId);
            ctx.put(SESSION_USER, u);
            ctx.next();
        }).onFailure(cause -> RestContext.fail(ctx, HttpResponseStatus.UNAUTHORIZED));
    }

    public static Future<UserSession> validate(RoutingContext ctx) {
        String sid = getSessionId(ctx);
        if (StringUtils.isBlank(sid) || sid.length() != 32) {
            UserSession session = new UserSession();
            session.visitor = true;
            String newSid = setSessionCookie(ctx);
            session.sId = newSid;
            session.uid = newSid;
            session.username = newSid;
            return Future.succeededFuture(session);
        }
        return getSession(sid).compose(u -> {
            if (null == u) {
                UserSession session = new UserSession();
                session.visitor = true;
                session.uid = sid;
                session.sId = sid;
                session.username = sid;
                return Future.succeededFuture(session);
            } else {
                return Future.succeededFuture(u);
            }
        });
    }

    /**
     * 用户登录
     * @param username  用户名
     * @return Void
     */
    public static Future<Void> logged(RoutingContext ctx, String uid, String username) {
        String sessionId = setSessionCookie(ctx);
        String value = uid + ";" + username + ";" + ctx.request().remoteAddress().hostAddress();
        return AppContext.REDIS.set(Arrays.asList(AUTH_SESSION + sessionId, value, "EX", String.valueOf(AUTH_SESSION_EXPIRE))).map(r -> null);
    }

    /**
     * 退出
     */
    public static void logout(RoutingContext ctx) {
        AppContext.REDIS.del(List.of(AUTH_SESSION + getSessionId(ctx)));
        setSessionCookie(ctx);
    }

    public static Cookie getCookie(RoutingContext ctx) {
        return ctx.request().getCookie(SESSION_COOKIE_NAME);
    }

    public static String getSessionId(RoutingContext ctx) {
        Cookie cookie = getCookie(ctx);
        if (null == cookie) {
            return ctx.get(SESSION_COOKIE_NAME);
        }
        return cookie.getValue();
    }

    public static UserSession sessionUser(RoutingContext ctx) {
        return ctx.get(SESSION_USER);
    }

    public static String username(RoutingContext ctx) {
        return sessionUser(ctx).username;
    }

    public static String uid(RoutingContext ctx) {
        return sessionUser(ctx).uid;
    }

    public static void setSessionCookie(RoutingContext ctx, String sid) {
        Cookie cookie = Cookie.cookie(SESSION_COOKIE_NAME, sid);
        cookie.setPath("/api");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(AUTH_SESSION_EXPIRE);
        ctx.response().addCookie(cookie);
    }

    public static String setSessionCookie(RoutingContext ctx) {
        String sid = StringUtils.uuid();
        setSessionCookie(ctx, sid);
        ctx.put(SESSION_USER, sid);
        log.info("session id {}", sid);
        return sid;
    }

    public static void refreshSession(String sessionId) {
        AppContext.REDIS.expire(List.of(AUTH_SESSION + sessionId, String.valueOf(AUTH_SESSION_EXPIRE)));
    }

    /**
     * 获取用户信息
     */
    public static Future<UserSession> getSession(String sessionId) {
        return AppContext.REDIS.get(AUTH_SESSION + sessionId).map(r -> {
            if (null != r) {
                UserSession userSession = new UserSession();
                String[] value = r.toString().split(";");
                userSession.sId = sessionId;
                userSession.uid = value[0];
                userSession.username = value[1];
                userSession.ip = value[2];
                userSession.visitor = false;
                return userSession;
            }
            return null;
        });
    }

}
