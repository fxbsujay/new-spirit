package cn.spirit.go.dao;

import cn.spirit.go.model.UserStatistics;
import cn.spirit.go.service.db.MongoStream;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import com.mongodb.client.result.UpdateResult;
import io.vertx.core.Future;
import org.bson.conversions.Bson;

public class UserStatisticsDao {

    private final MongoStream client;

    public UserStatisticsDao(MongoStream client) {
        this.client = client;
    }

    /**
     * 更新用户的在线时长统计
     * @param uid           用户ID
     * @param onlineTime    时长
     */
    public Future<Long> updateOnlineTime(String uid, Long onlineTime) {
        Bson combine = Updates.combine(Updates.inc("online_time", onlineTime), Updates.setOnInsert("uid", uid));
        return client.promiseOne(client.db().getCollection("user_statistics").updateOne(Filters.eq("uid", uid), combine, new UpdateOptions().upsert(true)))
                .map(UpdateResult::getModifiedCount);
    }

    public Future<UserStatistics> findOneById(String uid) {
        return client.findOne("user_statistics", Filters.eq("uid", uid), MongoStream.exclude(MongoStream.ID_KEY, "uid")).compose(obj -> {
            UserStatistics statistics = new UserStatistics();
            if (obj == null) {
                statistics.onlineTime = 0L;
                statistics.uid = uid;
                return Future.succeededFuture(statistics);
            }
            statistics.onlineTime = obj.getLong("online_time");
            statistics.uid = obj.getString("uid");
            return Future.succeededFuture(statistics);
        });
    }
}
