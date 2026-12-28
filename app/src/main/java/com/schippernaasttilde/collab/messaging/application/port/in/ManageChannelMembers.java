package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

@UseCase
public interface ManageChannelMembers {

  /** With only the caller's own id, they join. */
  Either<MessagingFailure, Void> add(UUID userId, UUID channelId, Collection<UUID> newMembers);

  Either<MessagingFailure, Void> changeRole(
      UUID userId, UUID channelId, UUID memberId, ChannelView.Role role);

  /** Only for the caller. Also in DMs and archived channels. */
  Either<MessagingFailure, Void> mute(UUID userId, UUID channelId, boolean muted);

  /** With the caller's own id, they leave. */
  Either<MessagingFailure, Void> remove(UUID userId, UUID channelId, UUID memberId);

  /**
   * Tells everyone who was in a workspace that it was deleted or restored: whichever it is by now.
   * Can be repeated.
   */
  Either<MessagingFailure, Void> tellWorkspaceChanged(UUID workspaceId);

  /** Takes someone who left the workspace out of its channels. Can be repeated. */
  Either<MessagingFailure, Void> removeFromWorkspace(UUID userId, UUID workspaceId, Instant leftAt);
}
