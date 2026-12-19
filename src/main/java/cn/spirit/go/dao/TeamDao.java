package cn.spirit.go.dao;

import cn.spirit.go.service.db.MongoStream;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;

/**
 * 公会
 */
public class TeamDao {


    private final MongoStream client;

    public TeamDao(MongoStream client) {
        this.client = client;
    }

    public Future<String> insert(JsonObject obj) {
        return client.insertOne("team", obj);
    }


    /**
     * 判断是否存在该公会
     * @param teamId 公会ID
     */
    public Future<Boolean> exist(String teamId) {
        return client.count("team", Filters.eq(MongoStream.ID_KEY, teamId)).map(v -> v > 0);
    }

    /**
     * 判断是否已经在公会中
     * @param uid 用户id ， createdBy == uid || uid in members
     */
    public Future<Boolean> inTeam(String uid) {
        return client.count("team", Filters.or(Filters.eq("createdBy", uid), Filters.eq("members", uid))).map(v -> v > 0);
    }

    /**
     * 加入到某个公会中
     * @param uid 用户ID
     * @param teamId 公会ID
     */
    public Future<Boolean> join(String uid, String teamId) {
        return client.updateOne("team", Filters.eq(MongoStream.ID_KEY, teamId), Updates.addToSet("members", uid))
                .map(v -> v > 0);
    }
}
