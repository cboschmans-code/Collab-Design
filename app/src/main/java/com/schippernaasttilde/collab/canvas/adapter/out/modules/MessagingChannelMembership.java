package com.schippernaasttilde.collab.canvas.adapter.out.modules;

import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.messaging.ChannelAccess;
import com.schippernaasttilde.collab.messaging.ChannelDirectory;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class MessagingChannelMembership implements ChannelMembership {

  private final ChannelAccess channels;
  private final ChannelDirectory directory;

  MessagingChannelMembership(ChannelAccess channels, ChannelDirectory directory) {
    this.channels = channels;
    this.directory = directory;
  }

  @Override
  public Set<UUID> joinedBy(UUID userId) {
    return channels.joinedChannelIds(userId);
  }

  @Override
  public Set<UUID> membersOf(UUID channelId) {
    return Set.copyOf(channels.memberIds(channelId));
  }

  @Override
  public boolean canShareWith(UUID userId, UUID channelId, UUID workspaceId) {
    return directory
        .find(channelId)
        .filter(it -> it.workspaceId().equals(workspaceId))
        .filter(it -> channels.canRead(userId, channelId))
        .isPresent();
  }

  @Override
  public Optional<String> nameFor(UUID userId, UUID channelId) {
    return channels.canRead(userId, channelId)
        ? directory.find(channelId).map(ChannelDirectory.ChannelName::name)
        : Optional.empty();
  }
}
