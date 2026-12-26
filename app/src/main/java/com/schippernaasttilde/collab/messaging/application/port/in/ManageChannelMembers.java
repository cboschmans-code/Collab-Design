package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

public interface ManageChannelMembers {

  /** With only the caller's own id, they join. */
  Either<MessagingError, Void> add(UUID userId, UUID channelId, Collection<UUID> newMembers);

  Either<MessagingError, Void> changeRole(
      UUID userId, UUID channelId, UUID memberId, ChannelView.Role role);

  /** Only for the caller. Also in DMs and archived channels. */
  Either<MessagingError, Void> mute(UUID userId, UUID channelId, boolean muted);

  /** With the caller's own id, they leave. */
  Either<MessagingError, Void> remove(UUID userId, UUID channelId, UUID memberId);

  /**
   * Tells everyone who was in a workspace that it was deleted or restored: whichever it is by now.
   * Can be repeated.
   */
  Either<MessagingError, Void> tellWorkspaceChanged(UUID workspaceId);

  /** Takes someone who left the workspace out of its channels. Can be repeated. */
  Either<MessagingError, Void> removeFromWorkspace(UUID userId, UUID workspaceId, Instant leftAt);
}
