package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Does nothing, and knows nobody, while Redis is down. */
public interface PresenceStore {

  /**
   * Returns the workspaces where this is news: all when the status changed, or those they are new
   * in.
   */
  Collection<UUID> seen(
      UUID userId, Collection<UUID> workspaceIds, PresenceView.Status status, Instant now);

  List<PresenceView> online(UUID workspaceId, Instant seenAfter);

  /** Forgets who was last seen before then. Returns the users by workspace. */
  Map<UUID, List<UUID>> removeStale(Instant seenBefore);
}
