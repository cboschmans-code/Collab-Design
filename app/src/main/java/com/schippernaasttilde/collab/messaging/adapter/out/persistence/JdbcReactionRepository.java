package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcReactionRepository implements ReactionRepository {

  private final JdbcClient jdbc;

  JdbcReactionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(MessageId messageId, UserId userId, Emoji emoji, Instant now) {
    return jdbc.sql(
                """
                insert into messaging.reactions (message_id, user_id, emoji, created_at)
                values (:message, :user, :emoji, :now) on conflict do nothing
                """)
            .param("message", messageId.value())
            .param("user", userId.value())
            .param("emoji", emoji.value())
            .param("now", Rows.utc(now))
            .update()
        > 0;
  }

  @Override
  public boolean remove(MessageId messageId, UserId userId, Emoji emoji) {
    return jdbc.sql(
                """
                delete from messaging.reactions
                where message_id = :message and user_id = :user and emoji = :emoji
                """)
            .param("message", messageId.value())
            .param("user", userId.value())
            .param("emoji", emoji.value())
            .update()
        > 0;
  }
}
