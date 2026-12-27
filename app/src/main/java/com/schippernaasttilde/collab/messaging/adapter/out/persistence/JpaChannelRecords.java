package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecord;
import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecords;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Writes at once: the rows of members that follow over JDBC refer to the channel. */
@Component
class JpaChannelRecords implements ChannelRecords {

  private final JpaChannels channels;
  private final ChannelMapper mapper;
  private final JdbcClient jdbc;
  private final TransactionLocks locks;

  JpaChannelRecords(
      JpaChannels channels, ChannelMapper mapper, JdbcClient jdbc, TransactionLocks locks) {
    this.channels = channels;
    this.mapper = mapper;
    this.jdbc = jdbc;
    this.locks = locks;
  }

  @Override
  public Optional<ChannelRecord> findById(UUID id) {
    return channels.findById(id).map(mapper::toRecord);
  }

  @Override
  public Optional<ChannelRecord> findAndLock(UUID id) {
    return channels.findWithLockById(id).map(mapper::toRecord);
  }

  @Override
  public Optional<ChannelRecord> findDm(UUID workspaceId, String key) {
    locks.acquire("dm:" + workspaceId + ":" + key);
    return channels.findByWorkspaceIdAndDmKey(workspaceId, key).map(mapper::toRecord);
  }

  @Override
  public boolean isNameTaken(UUID workspaceId, String name) {
    return channels.existsByWorkspaceIdAndName(workspaceId, name);
  }

  @Override
  public void save(ChannelRecord channel) {
    channels.saveAndFlush(mapper.toEntity(channel));
  }

  @Override
  public void recordMessage(UUID id, Instant sentAt) {
    jdbc.sql(
            """
            update messaging.channels set last_message_at = greatest(last_message_at, :sentAt)
            where id = :id
            """)
        .param("sentAt", Rows.utc(sentAt))
        .param("id", id)
        .update();
  }
}
