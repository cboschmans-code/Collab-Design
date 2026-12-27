package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Map;
import java.util.UUID;

public interface AuditTrail {
  void record(UUID workspaceId, UUID actor, String action, Map<String, String> details);
}
