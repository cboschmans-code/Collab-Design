package com.schippernaasttilde.collab.auth.application.port.in;

import java.util.Map;
import java.util.UUID;

public interface RecordAudit {

  /**
   * @param actorId null for the system
   */
  void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details);
}
