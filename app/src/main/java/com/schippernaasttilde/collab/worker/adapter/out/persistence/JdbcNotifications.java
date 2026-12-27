package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationQueries;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecord;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecords;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.application.view.NotificationView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcNotifications implements NotificationRecords, NotificationQueries {

  private record Key(UUID userId, UUID sourceEventId, String kind) {}

  private record Saved(Key key, UUID id) {}

  private final JdbcClient jdbc;

  JdbcNotifications(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** The update changes nothing, but makes PostgreSQL return rows that exist too. */
  @Override
  public List<NotificationRecord> saveAll(List<NotificationRecord> notifications) {
    if (notifications.isEmpty()) {
      return List.of();
    }
    var ids =
        jdbc
            .sql(
                """
                insert into worker.notifications as old
                  (id, workspace_id, user_id, kind, title, body, link, source_event_id, created_at)
                select id, workspace_id, user_id, kind, title, body, link, source_event_id,
                  cast(created_at as timestamptz)
                from unnest(:ids, :workspaces, :users, :kinds, :titles, :bodies, :links, :events,
                  :times) as it (id, workspace_id, user_id, kind, title, body, link,
                  source_event_id, created_at)
                on conflict (user_id, source_event_id, kind) do update set kind = old.kind
                returning id, user_id, source_event_id, kind
                """)
            .param("ids", uuids(notifications, NotificationRecord::id))
            .param("workspaces", uuids(notifications, NotificationRecord::workspaceId))
            .param("users", uuids(notifications, NotificationRecord::userId))
            .param("kinds", texts(notifications, NotificationRecord::kind))
            .param("titles", texts(notifications, NotificationRecord::title))
            .param("bodies", texts(notifications, NotificationRecord::body))
            .param("links", texts(notifications, NotificationRecord::link))
            .param("events", uuids(notifications, NotificationRecord::sourceEventId))
            .param("times", texts(notifications, it -> it.createdAt().toString()))
            .query((row, number) ->
                new Saved(
                    new Key(
                        row.getObject("user_id", UUID.class),
                        row.getObject("source_event_id", UUID.class),
                        row.getString("kind")),
                    row.getObject("id", UUID.class)))
            .list()
            .stream()
            .collect(Collectors.toMap(Saved::key, Saved::id));
    return notifications.stream()
        .map(it -> it.withId(ids.get(new Key(it.userId(), it.sourceEventId(), it.kind()))))
        .toList();
  }

  private static UUID[] uuids(
      List<NotificationRecord> from, Function<NotificationRecord, UUID> field) {
    return from.stream().map(field).toArray(UUID[]::new);
  }

  private static String[] texts(
      List<NotificationRecord> from, Function<NotificationRecord, String> field) {
    return from.stream().map(field).toArray(String[]::new);
  }

  @Override
  public void markRead(UUID userId, List<UUID> ids, Instant at) {
    jdbc.sql(
            """
            update worker.notifications set read_at = :at
            where user_id = :user and id = any(:ids) and read_at is null
            """)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("user", userId)
        .param("ids", ids.toArray(UUID[]::new))
        .update();
  }

  @Override
  public void markAllRead(UUID userId, Instant at) {
    jdbc.sql(
            """
            update worker.notifications set read_at = :at where user_id = :user and read_at is null
            """)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("user", userId)
        .update();
  }

  @Override
  public List<NotificationView> page(
      UUID userId, boolean unreadOnly, NotificationPosition after, int limit) {
    var query =
        jdbc.sql(
                "select * from worker.notifications where user_id = :user"
                    + (unreadOnly ? " and read_at is null" : "")
                    + (after == null ? "" : " and (created_at, id) < (:createdAt, :id)")
                    + " order by created_at desc, id desc limit :limit")
            .param("user", userId)
            .param("limit", limit);
    if (after != null) {
      query =
          query
              .param("createdAt", after.createdAt().atOffset(ZoneOffset.UTC))
              .param("id", after.id());
    }
    return query.query(JdbcNotifications::view).list();
  }

  private static NotificationView view(ResultSet row, int number) throws SQLException {
    var readAt = row.getObject("read_at", OffsetDateTime.class);
    return new NotificationView(
        row.getObject("id", UUID.class),
        row.getObject("workspace_id", UUID.class),
        row.getString("kind"),
        row.getString("title"),
        row.getString("body"),
        row.getString("link"),
        readAt == null ? null : readAt.toInstant(),
        row.getObject("created_at", OffsetDateTime.class).toInstant());
  }

  @Override
  public int unreadCount(UUID userId) {
    return jdbc.sql(
            "select count(*) from worker.notifications where user_id = ? and read_at is null")
        .param(userId)
        .query(Integer.class)
        .single();
  }
}
