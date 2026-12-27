package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelMemberRecords;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredChannelMemberRepository implements ChannelMemberRepository {

  private final ChannelMemberRecords records;

  StoredChannelMemberRepository(ChannelMemberRecords records) {
    this.records = records;
  }

  @Override
  public Optional<ChannelMember> find(ChannelId channelId, UserId userId) {
    return records.find(channelId.value(), userId.value()).map(ChannelMemberRecordMapper::toDomain);
  }

  @Override
  public List<ChannelMember> findAll(ChannelId channelId) {
    return records.findAll(channelId.value()).stream()
        .map(ChannelMemberRecordMapper::toDomain)
        .toList();
  }

  @Override
  public boolean hasOwner(ChannelId channelId) {
    return records.hasOwner(channelId.value());
  }

  @Override
  public boolean isOnlyOwner(ChannelId channelId, UserId userId) {
    return records.isOnlyOwner(channelId.value(), userId.value());
  }

  @Override
  public List<UserId> add(
      Channel channel, Collection<UserId> users, ChannelRole role, Instant now) {
    return records
        .add(
            channel.id().value(),
            channel.workspaceId().value(),
            users.stream().map(UserId::value).toList(),
            ChannelMemberRecordMapper.toRecord(role),
            now)
        .stream()
        .map(UserId::new)
        .toList();
  }

  @Override
  public void changeRole(ChannelId channelId, UserId userId, ChannelRole role) {
    records.changeRole(channelId.value(), userId.value(), ChannelMemberRecordMapper.toRecord(role));
  }

  @Override
  public void mute(ChannelId channelId, UserId userId, boolean muted) {
    records.mute(channelId.value(), userId.value(), muted);
  }

  @Override
  public void remove(ChannelId channelId, UserId userId) {
    records.remove(channelId.value(), userId.value());
  }

  @Override
  public List<ChannelId> removeFromWorkspace(
      UserId userId, WorkspaceId workspaceId, Instant before) {
    return records.removeFromWorkspace(userId.value(), workspaceId.value(), before).stream()
        .map(ChannelId::new)
        .toList();
  }

  @Override
  public void markRead(ChannelId channelId, UserId userId, MessageId lastRead) {
    records.markRead(channelId.value(), userId.value(), lastRead.value());
  }
}
