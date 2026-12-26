package com.schippernaasttilde.collab.messaging.application.port.in;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface PurgeMessages {

  Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  int purgeWorkspace(UUID workspaceId);
}
