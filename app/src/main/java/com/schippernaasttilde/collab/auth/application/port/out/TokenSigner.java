package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface TokenSigner {

  SignedToken accessToken(
      UserId userId, SessionId sessionId, String displayName, Map<UUID, WorkspaceRole> workspaces);

  SignedToken serviceToken(String clientId);

  /** Public keys only, as a JWK set. */
  Map<String, Object> publicKeys();

  record SignedToken(String value, Instant expiresAt, Duration timeToLive) {}
}
