package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ManageSession;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshToken;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.SessionInvalid;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.SessionRevoked;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.UserDisabled;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.auth.domain.service.RandomTokens;
import com.schippernaasttilde.collab.auth.domain.service.RefreshTokenRotation;
import com.schippernaasttilde.collab.auth.domain.service.RefreshTokenRotation.Outcome;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import io.vavr.control.Either;
import java.net.URI;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ManageSessionHandler implements ManageSession {

  private static final Logger LOG = LoggerFactory.getLogger(ManageSessionHandler.class);

  /** Each attempt fails only because another refresh of the same session succeeded. */
  private static final int MAX_ATTEMPTS = 10;

  private final SessionRepository sessions;
  private final UserRepository users;
  private final MemberQueries members;
  private final IdentityProvider identityProvider;
  private final TokenSigner signer;
  private final SecretCipher cipher;
  private final SessionPolicy policy;
  private final Clock clock;

  public ManageSessionHandler(
      SessionRepository sessions,
      UserRepository users,
      MemberQueries members,
      IdentityProvider identityProvider,
      TokenSigner signer,
      SecretCipher cipher,
      SessionPolicy policy,
      Clock clock) {
    this.sessions = sessions;
    this.users = users;
    this.members = members;
    this.identityProvider = identityProvider;
    this.signer = signer;
    this.cipher = cipher;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<AuthFailure, Refreshed> refresh(String token) {
    return refreshOrEnd(token).mapLeft(AuthFailures::of);
  }

  private Either<AuthError, Refreshed> refreshOrEnd(String token) {
    if (token == null || token.isBlank()) {
      return Either.left(new SessionInvalid());
    }
    var presented = RefreshTokenHash.of(token);
    for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
      var found = sessions.findByToken(presented);
      if (found.isEmpty()) {
        return Either.left(new SessionInvalid());
      }
      var result = tryRefresh(found.get(), presented);
      if (result.isPresent()) {
        return result.get();
      }
    }
    throw new IllegalStateException("The session kept changing during a refresh");
  }

  /** Empty when the session changed in the meantime, so the decision has to be made again. */
  private Optional<Either<AuthError, Refreshed>> tryRefresh(
      Session session, RefreshTokenHash presented) {
    var outcome = RefreshTokenRotation.decide(session, presented, clock.instant());
    if (outcome == Outcome.REUSED) {
      return Optional.of(end(session, new SessionRevoked()));
    }
    var user = users.findById(session.userId()).filter(User::isActive);
    if (user.isEmpty()) {
      return Optional.of(end(session, new UserDisabled()));
    }

    boolean changed = false;
    if (session.identityUncheckedFor(policy.identityCheckInterval(), clock.instant())) {
      switch (checkIdentity(session)) {
        case CONFIRMED -> changed = true;
        case UNREACHABLE -> {}
        case REFUSED -> {
          // Keycloak may accept a token only once, and another tab may just have used it.
          if (hasNewIdentityToken(session)) {
            return Optional.empty();
          }
          return Optional.of(end(session, new SessionInvalid()));
        }
      }
    }

    String token;
    if (outcome == Outcome.ROTATE) {
      token = RandomTokens.next();
      session.rotate(
          RefreshTokenHash.of(token),
          cipher.encrypt(token, context(session)),
          SessionPolicy.GRACE_WINDOW,
          clock.instant());
      changed = true;
    } else {
      token = cipher.decrypt(session.encryptedToken(), context(session));
    }
    if (changed && !sessions.save(session)) {
      return Optional.empty();
    }
    return Optional.of(Either.right(refreshed(session, user.get(), token)));
  }

  private enum IdentityCheck {
    CONFIRMED,
    REFUSED,
    UNREACHABLE
  }

  private IdentityCheck checkIdentity(Session session) {
    var context = context(session);
    try {
      var token =
          identityProvider.refresh(cipher.decrypt(session.encryptedIdentityToken(), context));
      if (token.isEmpty()) {
        return IdentityCheck.REFUSED;
      }
      session.confirmIdentity(cipher.encrypt(token.get(), context), clock.instant());
      return IdentityCheck.CONFIRMED;
    } catch (DependencyUnavailable e) {
      if (session.identityUncheckedFor(SessionPolicy.MAX_WITHOUT_IDENTITY_CHECK, clock.instant())) {
        throw e;
      }
      LOG.warn("Refreshed without asking Keycloak: sessionId={} ({})", context, e.getMessage());
      return IdentityCheck.UNREACHABLE;
    }
  }

  private boolean hasNewIdentityToken(Session session) {
    return sessions
        .findById(session.id())
        .filter(it -> !it.encryptedIdentityToken().equals(session.encryptedIdentityToken()))
        .isPresent();
  }

  private Refreshed refreshed(Session session, User user, String token) {
    var state = user.state();
    var accessToken =
        signer.accessToken(
            state.id(), session.id().value(), state.displayName(), members.rolesOf(state.id()));
    return new Refreshed(
        new RefreshToken(token, policy.timeToLive()),
        accessToken.value(),
        accessToken.expiresAt(),
        new Profile(
            state.id(),
            state.displayName(),
            state.email(),
            state.avatarAssetId(),
            state.timezone()));
  }

  @Override
  public Optional<URI> logout(String token) {
    if (token != null && !token.isBlank()) {
      sessions
          .findByToken(RefreshTokenHash.of(token))
          .ifPresent(session -> delete(session, "signed out"));
    }
    try {
      return Optional.of(identityProvider.endSessionUrl());
    } catch (DependencyUnavailable e) {
      return Optional.empty();
    }
  }

  @Override
  public Either<AuthFailure, Void> backchannelLogout(String logoutToken) {
    var identitySession = identityProvider.validateLogoutToken(logoutToken);
    if (identitySession.isEmpty()) {
      return Either.left(new AuthFailure.InvalidLogoutToken());
    }
    sessions
        .findByIdentitySession(identitySession.get())
        .forEach(session -> delete(session, "Keycloak session ended"));
    return Either.right(null);
  }

  @Override
  public List<SessionView> listSessions(UUID userId) {
    return sessions.findByUser(new UserId(userId)).stream()
        .map(Session::state)
        .map(it -> new SessionView(it.id(), it.createdAt(), it.lastUsedAt(), it.userAgent()))
        .sorted(Comparator.comparing(SessionView::lastUsedAt).reversed())
        .toList();
  }

  @Override
  public Either<AuthFailure, Void> revokeSession(UUID userId, UUID sessionId) {
    var session =
        sessions
            .findById(new SessionId(sessionId))
            .filter(it -> it.userId().value().equals(userId));
    if (session.isEmpty()) {
      return Either.left(new AuthFailure.NotFound());
    }
    // Or that browser would be signed in again at its next visit, without a password.
    identityProvider.endSession(
        cipher.decrypt(session.get().encryptedIdentityToken(), context(session.get())));
    delete(session.get(), "revoked by the user");
    return Either.right(null);
  }

  private <T> Either<AuthError, T> end(Session session, AuthError reason) {
    delete(session, reason.getClass().getSimpleName());
    return Either.left(reason);
  }

  private void delete(Session session, String reason) {
    sessions.delete(session);
    LOG.info(
        "Session ended: userId={} sessionId={} reason={}",
        session.userId().value(),
        session.id().value(),
        reason);
  }

  private static String context(Session session) {
    return SessionTokenCipher.context(session.id());
  }
}
