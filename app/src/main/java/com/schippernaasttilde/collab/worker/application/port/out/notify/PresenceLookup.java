package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.util.Set;
import java.util.UUID;

public interface PresenceLookup {

  /** Who of them is not looking at the app. Everyone, when we cannot tell. */
  Set<UUID> away(Set<UUID> userIds);
}
