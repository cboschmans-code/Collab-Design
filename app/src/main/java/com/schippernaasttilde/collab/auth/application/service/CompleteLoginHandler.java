package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.CompleteLoginUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshToken;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider.Identity;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore.LoginState;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.LoginExpired;
import com.schippernaasttilde.collab.auth.domain.factory.SessionFactory;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import io.vavr.control.Either;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CompleteLoginHandler implements CompleteLoginUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(CompleteLoginHandler.class);
  private static final int MAX_USER_AGENT = 300;

  private final IdentityProvider identityProvider;
  private final LoginStateStore logins;
  private final UserProvisioning provisioning;
  private final SessionRepository sessions;
  private final SessionFactory factory;
  private final SessionPolicy policy;

  public CompleteLoginHandler(
      IdentityProvider identityProvider,
      LoginStateStore logins,
      UserProvisioning provisioning,
      SessionRepository sessions,
      SessionFactory factory,
      SessionPolicy policy) {
    this.identityProvider = identityProvider;
    this.logins = logins;
    this.provisioning = provisioning;
    this.sessions = sessions;
    this.factory = factory;
    this.policy = policy;
  }

  @Override
  public Either<AuthFailure, SignedIn> handle(CompleteLogin command) {
    return Either.narrow(
            startedLogin(command)
                .flatMap(login ->
                    identityProvider
                        .exchangeCode(command.code(), login.nonce(), login.codeVerifier())
                        .<Either<AuthError, SignedIn>>map(identity ->
                            provisioning
                                .signIn(identity)
                                .map(userId ->
                                    new SignedIn(
                                        startSession(userId, identity, command.userAgent()),
                                        login.returnTo()))))
                .orElseGet(() -> Either.left(new LoginExpired())))
        .mapLeft(AuthFailures::of);
  }

  private Optional<LoginState> startedLogin(CompleteLogin command) {
    return logins
        .take(command.state())
        .filter(login -> login.browserHash().equals(LoginBrowser.hash(command.browser())));
  }

  private RefreshToken startSession(UserId userId, Identity identity, String userAgent) {
    var started =
        factory.start(userId, shorten(userAgent), identity.session(), identity.refreshToken());
    var session = started.session();
    if (!sessions.save(session)) {
      throw new IllegalStateException("A new session cannot exist yet");
    }
    LOG.info("Signed in: userId={} sessionId={}", userId.value(), session.id().value());
    return new RefreshToken(started.token(), policy.timeToLive());
  }

  private static String shorten(String userAgent) {
    return userAgent != null && userAgent.length() > MAX_USER_AGENT
        ? userAgent.substring(0, MAX_USER_AGENT)
        : userAgent;
  }
}
