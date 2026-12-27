package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationSettingsRecord;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationSettingsRecords;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcNotificationSettings implements NotificationSettingsRecords {

  private final JdbcClient jdbc;

  JdbcNotificationSettings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<NotificationSettingsRecord> find(UUID userId) {
    return jdbc.sql(
            """
            select push_enabled, quiet_from, quiet_to from worker.notification_settings
            where user_id = ?
            """)
        .param(userId)
        .query((row, number) ->
            new NotificationSettingsRecord(
                row.getBoolean("push_enabled"),
                row.getObject("quiet_from", LocalTime.class),
                row.getObject("quiet_to", LocalTime.class)))
        .optional();
  }

  @Override
  public void save(UUID userId, NotificationSettingsRecord settings, Instant at) {
    jdbc.sql(
            """
            insert into worker.notification_settings
              (user_id, push_enabled, quiet_from, quiet_to, updated_at)
            values (:user, :enabled, :from, :to, :at)
            on conflict (user_id) do update
              set push_enabled = excluded.push_enabled, quiet_from = excluded.quiet_from,
                  quiet_to = excluded.quiet_to, updated_at = excluded.updated_at
            """)
        .param("user", userId)
        .param("enabled", settings.pushEnabled())
        .param("from", settings.quietFrom(), Types.TIME)
        .param("to", settings.quietTo(), Types.TIME)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
