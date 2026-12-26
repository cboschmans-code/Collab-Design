package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.domain.model.ChannelId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.Optional;
import java.util.Set;

public interface ChannelMembership {

  Set<ChannelId> joinedBy(UserId userId);

  Set<UserId> membersOf(ChannelId channelId);

  /** Whether the user can see this channel, and it belongs to the workspace. */
  boolean canShareWith(UserId userId, ChannelId channelId, WorkspaceId workspaceId);

  /** Empty for a DM, and for a channel that the user cannot read. */
  Optional<String> nameFor(UserId userId, ChannelId channelId);
}
