package com.schippernaasttilde.collab.auth.application.port.in;

import java.util.Map;
import java.util.UUID;

public interface RecordAudit {

  void record(UUID workspaceId, String action, Map<String, String> details);
}
