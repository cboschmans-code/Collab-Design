package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@UseCase
public interface ManageSession {

  Either<AuthFailure, Refreshed> refresh(String token);

  /**
   * Also succeeds without a session.
   *
   * @return where to sign out of Keycloak, empty when it does not answer
   */
  Optional<URI> logout(String token);

  Either<AuthFailure, Void> backchannelLogout(String logoutToken);

  /** Last used first. */
  List<SessionView> listSessions(UUID userId);

  Either<AuthFailure, Void> revokeSession(UUID userId, UUID sessionId);

  record Refreshed(
      RefreshToken refreshToken, String accessToken, Instant expiresAt, Profile user) {}

  record Profile(UUID id, String displayName, String email, UUID avatarAssetId, String timezone) {}

  record SessionView(UUID id, Instant createdAt, Instant lastUsedAt, String userAgent) {}
}
