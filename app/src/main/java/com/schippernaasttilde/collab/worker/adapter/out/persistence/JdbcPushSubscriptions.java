package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecords;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcPushSubscriptions implements PushSubscriptionRecords {

  private final JdbcClient jdbc;

  JdbcPushSubscriptions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<PushSubscriptionRecord> findAll(UUID userId) {
    return jdbc.sql(
            """
            select id, user_id, endpoint, p256dh, auth from worker.push_subscriptions
            where user_id = ? order by created_at
            """)
        .param(userId)
        .query((row, number) ->
            new PushSubscriptionRecord(
                row.getObject("id", UUID.class),
                row.getObject("user_id", UUID.class),
                row.getString("endpoint"),
                row.getString("p256dh"),
                row.getString("auth")))
        .list();
  }

  @Override
  public void save(PushSubscriptionRecord it, String userAgent, Instant at) {
    jdbc.sql(
            """
            insert into worker.push_subscriptions
              (id, user_id, endpoint, p256dh, auth, user_agent, created_at)
            values (:id, :user, :endpoint, :p256dh, :auth, :userAgent, :at)
            on conflict (endpoint) do update
              set user_id = excluded.user_id, p256dh = excluded.p256dh, auth = excluded.auth,
                  user_agent = excluded.user_agent
            """)
        .param("id", it.id())
        .param("user", it.userId())
        .param("endpoint", it.endpoint())
        .param("p256dh", it.p256dh())
        .param("auth", it.auth())
        .param("userAgent", userAgent, Types.VARCHAR)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void delete(UUID userId, String endpoint) {
    jdbc.sql("delete from worker.push_subscriptions where user_id = ? and endpoint = ?")
        .params(userId, endpoint)
        .update();
  }

  @Override
  public void markSuccess(UUID id, Instant at) {
    jdbc.sql("update worker.push_subscriptions set last_success_at = ? where id = ?")
        .params(at.atOffset(ZoneOffset.UTC), id)
        .update();
  }
}
