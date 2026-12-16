package cn.spirit.go.dao;

import cn.spirit.go.service.db.MongoStream;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import org.bson.conversions.Bson;
import java.util.List;

/**
 * 对局记录
 */
public class GameDao {

    private final MongoStream client;

    public GameDao(MongoStream client) {
        this.client = client;
    }

    public Future<List<JsonObject>> findPage(Bson query, JsonObject fields, int page) {
        return client.findPage("game", query, Sorts.descending("startTime"), fields, page, 10);
    }

    public Future<Long> count(Bson query) {
        return client.count("game", query);
    }

    public Future<String> insert(JsonObject obj) {
        return client.insertOne("game", obj);
    }

    public Future<JsonObject> selectByCode(String code) {
        return client.findOne("game", Filters.eq("code", code), JsonObject.of());
    }
}
