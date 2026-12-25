package com.schippernaasttilde.collab.messaging;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public interface MessagingRetention {

  int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);
}
