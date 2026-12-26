package com.schippernaasttilde.collab.worker.application.port.out.retention;

import java.util.UUID;

public interface AuditTrail {
  void purged(UUID workspaceId, String kind, int count);
}
