package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.ChannelDirectory.ChannelName;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@UseCase
public interface CheckChannelAccess {

  boolean canRead(UUID userId, UUID channelId);

  boolean canPost(UUID userId, UUID channelId);

  Set<UUID> readableChannelIds(UUID userId, UUID workspaceId);

  List<UUID> memberIds(UUID channelId);

  /** Without an access check. */
  Optional<ChannelName> nameOf(UUID channelId);

  /** The channels and DMs someone is in, in all their workspaces. */
  /** Without those of deleted workspaces. */
  Set<UUID> joinedChannelIds(UUID userId);

  boolean isInWorkspace(UUID userId, UUID workspaceId);

  /** Drops cached answers, after a role or membership changed. */
  void forget(UUID userId, UUID workspaceId);
}
