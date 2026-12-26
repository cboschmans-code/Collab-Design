package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.QuietHours;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcNotificationSettings implements NotificationSettingsRepository {

  private final JdbcClient jdbc;

  JdbcNotificationSettings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<NotificationSettings> find(UUID userId) {
    return jdbc.sql(
            """
            select push_enabled, quiet_from, quiet_to from worker.notification_settings
            where user_id = ?
            """)
        .param(userId)
        .query((row, number) -> {
          var from = row.getObject("quiet_from", LocalTime.class);
          var to = row.getObject("quiet_to", LocalTime.class);
          return new NotificationSettings(
              row.getBoolean("push_enabled"),
              from == null || to == null
                  ? Optional.empty()
                  : Optional.of(new QuietHours(from, to)));
        })
        .optional();
  }

  @Override
  public void save(UUID userId, NotificationSettings settings, Instant at) {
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
        .param("from", settings.quietHours().map(QuietHours::from).orElse(null), Types.TIME)
        .param("to", settings.quietHours().map(QuietHours::to).orElse(null), Types.TIME)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
