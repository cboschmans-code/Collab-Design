package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface TokenSigner {

  SignedToken accessToken(
      UUID userId, UUID sessionId, String displayName, Map<UUID, WorkspaceRole> workspaces);

  SignedToken serviceToken(String clientId);

  /** Public keys only, as a JWK set. */
  Map<String, Object> publicKeys();

  record SignedToken(String value, Instant expiresAt, Duration timeToLive) {}
}
