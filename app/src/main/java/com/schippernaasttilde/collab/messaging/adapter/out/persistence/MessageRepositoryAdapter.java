package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Writes at once: what follows over JDBC refers to the message. */
@Component
class MessageRepositoryAdapter implements MessageRepository {

  private final JpaMessages messages;
  private final MessageMapper mapper;
  private final JdbcClient jdbc;
  private final TransactionLocks locks;

  MessageRepositoryAdapter(
      JpaMessages messages, MessageMapper mapper, JdbcClient jdbc, TransactionLocks locks) {
    this.messages = messages;
    this.mapper = mapper;
    this.jdbc = jdbc;
    this.locks = locks;
  }

  @Override
  public Optional<Message> findById(MessageId id) {
    return messages.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<Message> findSent(UserId author, ClientMessageId clientId) {
    locks.acquire("message:" + author.value() + ":" + clientId.value());
    return messages.findByAuthorIdAndClientId(author.value(), clientId.value()).map(this::toDomain);
  }

  @Override
  public void save(Message message) {
    messages.saveAndFlush(mapper.toEntity(message.state()));
  }

  @Override
  public void recordReply(Message root, Message reply) {
    jdbc.sql(
            """
            update messaging.messages
            set reply_count = reply_count + 1,
                last_reply_at = greatest(last_reply_at, :repliedAt)
            where id = :root
            """)
        .param("repliedAt", Rows.utc(reply.createdAt()))
        .param("root", root.id().value())
        .update();
    addParticipant(root, root);
    addParticipant(root, reply);
  }

  private void addParticipant(Message root, Message message) {
    jdbc.sql(
            """
            insert into messaging.thread_participants (root_id, user_id, joined_at)
            values (:root, :user, :joinedAt) on conflict do nothing
            """)
        .param("root", root.id().value())
        .param("user", message.authorId().value())
        .param("joinedAt", Rows.utc(message.createdAt()))
        .update();
  }

  @Override
  public Set<UserId> threadParticipants(MessageId rootId) {
    return jdbc
        .sql("select user_id from messaging.thread_participants where root_id = :root")
        .param("root", rootId.value())
        .query(UUID.class)
        .list()
        .stream()
        .map(UserId::new)
        .collect(java.util.stream.Collectors.toSet());
  }

  /** Skips a message that someone replies to right now: it has the row locked. */
  @Override
  @Transactional
  public int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    var purged =
        jdbc.sql(
                """
                select id from messaging.messages m
                where deleted_at < :cutoff and workspace_id <> all(:skip)
                  and (text <> '' or not exists (
                    select 1 from messaging.messages r where r.thread_root_id = m.id))
                order by deleted_at limit :limit for update skip locked
                """)
            .param("cutoff", Rows.utc(cutoff))
            .param("skip", skipWorkspaces.toArray(UUID[]::new))
            .param("limit", limit)
            .query(UUID.class)
            .list()
            .toArray(UUID[]::new);
    if (purged.length > 0) {
      remove(purged);
    }
    return purged.length;
  }

  private void remove(UUID[] ids) {
    update("delete from messaging.reactions where message_id = any(:ids)", ids);
    // Only what is left of these can still be seen, in a thread.
    update(
        """
        update messaging.messages set text = '', mentions = '{}', asset_ids = '{}'
        where id = any(:ids)
        """,
        ids);
    update(
        """
        update messaging.messages root set reply_count = root.reply_count - gone.replies
        from (select thread_root_id, count(*) as replies from messaging.messages
              where id = any(:ids) and thread_root_id is not null group by thread_root_id) gone
        where root.id = gone.thread_root_id
        """,
        ids);
    update(
        "delete from messaging.messages where id = any(:ids) and thread_root_id is not null", ids);
    update(
        """
        delete from messaging.thread_participants p
        where root_id = any(:ids) and not exists (
          select 1 from messaging.messages r where r.thread_root_id = p.root_id)
        """,
        ids);
    update(
        """
        delete from messaging.messages m
        where id = any(:ids) and not exists (
          select 1 from messaging.messages r where r.thread_root_id = m.id)
        """,
        ids);
  }

  private void update(String sql, UUID[] ids) {
    jdbc.sql(sql).param("ids", ids).update();
  }

  private Message toDomain(MessageEntity entity) {
    return Message.restore(mapper.toState(entity));
  }
}
