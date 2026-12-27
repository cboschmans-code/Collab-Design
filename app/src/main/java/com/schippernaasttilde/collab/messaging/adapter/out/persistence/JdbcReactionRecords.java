package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.application.port.out.ReactionRecords;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcReactionRecords implements ReactionRecords {

  private final JdbcClient jdbc;

  JdbcReactionRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(UUID messageId, UUID userId, String emoji, Instant now) {
    return jdbc.sql(
                """
                insert into messaging.reactions (message_id, user_id, emoji, created_at)
                values (:message, :user, :emoji, :now) on conflict do nothing
                """)
            .param("message", messageId)
            .param("user", userId)
            .param("emoji", emoji)
            .param("now", Rows.utc(now))
            .update()
        > 0;
  }

  @Override
  public boolean remove(UUID messageId, UUID userId, String emoji) {
    return jdbc.sql(
                """
                delete from messaging.reactions
                where message_id = :message and user_id = :user and emoji = :emoji
                """)
            .param("message", messageId)
            .param("user", userId)
            .param("emoji", emoji)
            .update()
        > 0;
  }
}
