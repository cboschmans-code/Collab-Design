package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TrackPresence {

  /**
   * Tells the workspaces that someone is there. Has to be repeated within 60 seconds.
   *
   * @param workspaceIds where they were a member when they signed in
   */
  void heartbeat(UUID userId, Collection<UUID> workspaceIds, PresenceView.Status status);

  void typing(UUID userId, UUID channelId);

  Either<MessagingError, List<PresenceView>> online(UUID userId, UUID workspaceId);

  /** Reports who has stopped sending heartbeats as offline. */
  void expireStale();
}
