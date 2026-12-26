package com.schippernaasttilde.collab.messaging.adapter.in.api;

import com.schippernaasttilde.collab.messaging.ChannelAccess;
import com.schippernaasttilde.collab.messaging.ChannelDirectory;
import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ChannelAccessAdapter implements ChannelAccess, ChannelDirectory {

  private final CheckChannelAccess access;

  ChannelAccessAdapter(CheckChannelAccess access) {
    this.access = access;
  }

  @Override
  public boolean canRead(UUID userId, UUID channelId) {
    return access.canRead(userId, channelId);
  }

  @Override
  public boolean canPost(UUID userId, UUID channelId) {
    return access.canPost(userId, channelId);
  }

  @Override
  public Set<UUID> readableChannelIds(UUID userId, UUID workspaceId) {
    return access.readableChannelIds(userId, workspaceId);
  }

  @Override
  public Set<UUID> joinedChannelIds(UUID userId) {
    return access.joinedChannelIds(userId);
  }

  @Override
  public List<UUID> memberIds(UUID channelId) {
    return access.memberIds(channelId);
  }

  @Override
  public Optional<ChannelName> find(UUID channelId) {
    return access.nameOf(channelId);
  }
}
