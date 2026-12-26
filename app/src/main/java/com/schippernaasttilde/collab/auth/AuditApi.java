package com.schippernaasttilde.collab.auth;

import java.util.Map;
import java.util.UUID;

/** For what other modules do that belongs in the audit log of a workspace. */
public interface AuditApi {

  /** By the system, not by a user. */
  void record(UUID workspaceId, String action, Map<String, String> details);

  /** By a user, in the transaction of what they did. */
  void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details);
}
