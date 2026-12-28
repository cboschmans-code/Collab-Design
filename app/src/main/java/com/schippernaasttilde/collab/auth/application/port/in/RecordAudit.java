package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.Map;
import java.util.UUID;

@UseCase
public interface RecordAudit {

  /**
   * @param actorId null for the system
   */
  void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details);
}
