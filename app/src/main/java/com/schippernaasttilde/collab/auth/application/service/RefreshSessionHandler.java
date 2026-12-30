package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase;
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
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.auth.domain.service.RandomTokens;
import com.schippernaasttilde.collab.auth.domain.service.RefreshTokenRotation;
import com.schippernaasttilde.collab.auth.domain.service.RefreshTokenRotation.Outcome;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RefreshSessionHandler implements RefreshSessionUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(RefreshSessionHandler.class);

  /** Each attempt fails only because another refresh of the same session succeeded. */
  private static final int MAX_ATTEMPTS = 10;

  private final SessionRepository sessions;
  private final UserRepository users;
  private final MemberQueries members;
  private final IdentityProvider identityProvider;
  private final TokenSigner signer;
  private final SecretCipher cipher;
  private final SessionEnding ending;
  private final SessionPolicy policy;
  private final Clock clock;

  public RefreshSessionHandler(
      SessionRepository sessions,
      UserRepository users,
      MemberQueries members,
      IdentityProvider identityProvider,
      TokenSigner signer,
      SecretCipher cipher,
      SessionEnding ending,
      SessionPolicy policy,
      Clock clock) {
    this.sessions = sessions;
    this.users = users;
    this.members = members;
    this.identityProvider = identityProvider;
    this.signer = signer;
    this.cipher = cipher;
    this.ending = ending;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<AuthFailure, Refreshed> handle(RefreshSession command) {
    return refreshOrEnd(command.token()).mapLeft(AuthFailures::of);
  }

  private Either<AuthError, Refreshed> refreshOrEnd(String token) {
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

  private <T> Either<AuthError, T> end(Session session, AuthError reason) {
    ending.end(session, reason.getClass().getSimpleName());
    return Either.left(reason);
  }

  private static String context(Session session) {
    return SessionTokenCipher.context(session.id());
  }
}
