package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelName;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Writes at once: the rows of members that follow over JDBC refer to the channel. */
@Component
class ChannelRepositoryAdapter implements ChannelRepository {

  private final JpaChannels channels;
  private final ChannelMapper mapper;
  private final JdbcClient jdbc;
  private final TransactionLocks locks;

  ChannelRepositoryAdapter(
      JpaChannels channels, ChannelMapper mapper, JdbcClient jdbc, TransactionLocks locks) {
    this.channels = channels;
    this.mapper = mapper;
    this.jdbc = jdbc;
    this.locks = locks;
  }

  @Override
  public Optional<Channel> findById(ChannelId id) {
    return channels.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<Channel> findAndLock(ChannelId id) {
    return channels.findWithLockById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<Channel> findDm(WorkspaceId workspaceId, DmKey key) {
    locks.acquire("dm:" + workspaceId.value() + ":" + key.value());
    return channels.findByWorkspaceIdAndDmKey(workspaceId.value(), key.value()).map(this::toDomain);
  }

  @Override
  public boolean isNameTaken(WorkspaceId workspaceId, ChannelName name) {
    return channels.existsByWorkspaceIdAndName(workspaceId.value(), name.value());
  }

  @Override
  public void save(Channel channel) {
    channels.saveAndFlush(mapper.toEntity(channel.state()));
  }

  @Override
  public void recordMessage(ChannelId id, Instant sentAt) {
    jdbc.sql(
            """
            update messaging.channels set last_message_at = greatest(last_message_at, :sentAt)
            where id = :id
            """)
        .param("sentAt", Rows.utc(sentAt))
        .param("id", id.value())
        .update();
  }

  private Channel toDomain(ChannelEntity entity) {
    return Channel.restore(mapper.toState(entity));
  }
}
