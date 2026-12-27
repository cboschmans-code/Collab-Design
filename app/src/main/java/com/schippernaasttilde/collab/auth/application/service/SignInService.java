package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshToken;
import com.schippernaasttilde.collab.auth.application.port.in.SignIn;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider.Identity;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore.LoginState;
import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.LoginExpired;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.ReturnToPath;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SignInService implements SignIn {

  private static final Logger LOG = LoggerFactory.getLogger(SignInService.class);
  private static final int MAX_USER_AGENT = 300;

  private final IdentityProvider identityProvider;
  private final LoginStateStore logins;
  private final UserProvisioning provisioning;
  private final SessionRepository sessions;
  private final SecretCipher cipher;
  private final SessionPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public SignInService(
      IdentityProvider identityProvider,
      LoginStateStore logins,
      UserProvisioning provisioning,
      SessionRepository sessions,
      SecretCipher cipher,
      SessionPolicy policy,
      IdGenerator ids,
      Clock clock) {
    this.identityProvider = identityProvider;
    this.logins = logins;
    this.provisioning = provisioning;
    this.sessions = sessions;
    this.cipher = cipher;
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public Either<AuthFailure, LoginStarted> startLogin(String returnTo, String browser) {
    return ReturnToPath.validateThenCreate(returnTo)
        .toEither()
        .<AuthError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(path ->
            start(path, browser == null || browser.isBlank() ? RandomTokens.next() : browser))
        .mapLeft(AuthFailures::of);
  }

  private LoginStarted start(ReturnToPath returnTo, String browser) {
    var state = RandomTokens.next();
    var nonce = RandomTokens.next();
    var codeVerifier = RandomTokens.next();
    // First, so nothing is stored when Keycloak does not answer.
    var url = identityProvider.authorizeUrl(state, nonce, codeVerifier);
    logins.put(state, new LoginState(nonce, codeVerifier, returnTo.value(), hash(browser)));
    return new LoginStarted(url, browser);
  }

  @Override
  public Either<AuthFailure, SignedIn> completeLogin(CompleteLogin command) {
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
    if (command.code() == null || command.state() == null || command.browser() == null) {
      return Optional.empty();
    }
    return logins
        .take(command.state())
        .filter(login -> login.browserHash().equals(hash(command.browser())));
  }

  private RefreshToken startSession(UserId userId, Identity identity, String userAgent) {
    var id = new SessionId(ids.next());
    var context = id.value().toString();
    var token = RandomTokens.next();
    var session =
        Session.start(
            id,
            userId,
            shorten(userAgent),
            identity.session(),
            cipher.encrypt(identity.refreshToken(), context),
            RefreshTokenHash.of(token),
            cipher.encrypt(token, context),
            clock.instant());
    if (!sessions.save(session)) {
      throw new IllegalStateException("A new session cannot exist yet");
    }
    LOG.info("Signed in: userId={} sessionId={}", userId.value(), context);
    return new RefreshToken(token, policy.timeToLive());
  }

  private static String hash(String browser) {
    return RefreshTokenHash.of(browser).value();
  }

  private static String shorten(String userAgent) {
    return userAgent != null && userAgent.length() > MAX_USER_AGENT
        ? userAgent.substring(0, MAX_USER_AGENT)
        : userAgent;
  }
}
