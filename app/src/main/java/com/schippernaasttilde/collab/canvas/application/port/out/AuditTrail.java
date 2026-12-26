package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.Map;

public interface AuditTrail {
  void record(WorkspaceId workspaceId, UserId actor, String action, Map<String, String> details);
}
