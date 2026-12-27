package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecords;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelName;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredChannelRepository implements ChannelRepository {

  private final ChannelRecords records;

  StoredChannelRepository(ChannelRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Channel> findById(ChannelId id) {
    return records.findById(id.value()).map(ChannelRecordMapper::toDomain);
  }

  @Override
  public Optional<Channel> findAndLock(ChannelId id) {
    return records.findAndLock(id.value()).map(ChannelRecordMapper::toDomain);
  }

  @Override
  public Optional<Channel> findDm(WorkspaceId workspaceId, DmKey key) {
    return records.findDm(workspaceId.value(), key.value()).map(ChannelRecordMapper::toDomain);
  }

  @Override
  public boolean isNameTaken(WorkspaceId workspaceId, ChannelName name) {
    return records.isNameTaken(workspaceId.value(), name.value());
  }

  @Override
  public void save(Channel channel) {
    records.save(ChannelRecordMapper.toRecord(channel));
  }

  @Override
  public void recordMessage(ChannelId id, Instant sentAt) {
    records.recordMessage(id.value(), sentAt);
  }
}
