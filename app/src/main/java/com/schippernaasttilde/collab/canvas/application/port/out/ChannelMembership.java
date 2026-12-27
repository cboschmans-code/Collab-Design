package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ChannelMembership {

  Set<UUID> joinedBy(UUID userId);

  Set<UUID> membersOf(UUID channelId);

  /** Whether the user can see this channel, and it belongs to the workspace. */
  boolean canShareWith(UUID userId, UUID channelId, UUID workspaceId);

  /** Empty for a DM, and for a channel that the user cannot read. */
  Optional<String> nameFor(UUID userId, UUID channelId);
}
