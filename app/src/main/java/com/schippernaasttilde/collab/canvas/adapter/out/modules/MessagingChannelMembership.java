package com.schippernaasttilde.collab.canvas.adapter.out.modules;

import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.domain.model.ChannelId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.ChannelAccess;
import com.schippernaasttilde.collab.messaging.ChannelDirectory;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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
  public Set<ChannelId> joinedBy(UserId userId) {
    return channels.joinedChannelIds(userId.value()).stream()
        .map(ChannelId::new)
        .collect(Collectors.toSet());
  }

  @Override
  public Set<UserId> membersOf(ChannelId channelId) {
    return channels.memberIds(channelId.value()).stream()
        .map(UserId::new)
        .collect(Collectors.toSet());
  }

  @Override
  public boolean canShareWith(UserId userId, ChannelId channelId, WorkspaceId workspaceId) {
    return directory
        .find(channelId.value())
        .filter(it -> it.workspaceId().equals(workspaceId.value()))
        .filter(it -> channels.canRead(userId.value(), channelId.value()))
        .isPresent();
  }

  @Override
  public Optional<String> nameFor(UserId userId, ChannelId channelId) {
    return channels.canRead(userId.value(), channelId.value())
        ? directory.find(channelId.value()).map(ChannelDirectory.ChannelName::name)
        : Optional.empty();
  }
}
