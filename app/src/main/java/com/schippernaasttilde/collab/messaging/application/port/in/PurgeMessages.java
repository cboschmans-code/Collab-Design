package com.schippernaasttilde.collab.messaging.application.port.in;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public interface PurgeMessages {

  int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);
}
