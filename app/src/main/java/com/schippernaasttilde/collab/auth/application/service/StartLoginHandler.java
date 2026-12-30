package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.StartLoginUseCase;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore;
import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore.LoginState;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.model.ReturnToPath;
import com.schippernaasttilde.collab.auth.domain.service.RandomTokens;
import io.vavr.control.Either;
import java.util.List;

public class StartLoginHandler implements StartLoginUseCase {

  private final IdentityProvider identityProvider;
  private final LoginStateStore logins;

  public StartLoginHandler(IdentityProvider identityProvider, LoginStateStore logins) {
    this.identityProvider = identityProvider;
    this.logins = logins;
  }

  @Override
  public Either<AuthFailure, LoginStarted> handle(StartLogin command) {
    return ReturnToPath.validateThenCreate(command.returnTo())
        .toEither()
        .<AuthError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(path ->
            start(
                path,
                command.browser() == null || command.browser().isBlank()
                    ? RandomTokens.next()
                    : command.browser()))
        .mapLeft(AuthFailures::of);
  }

  private LoginStarted start(ReturnToPath returnTo, String browser) {
    var state = RandomTokens.next();
    var nonce = RandomTokens.next();
    var codeVerifier = RandomTokens.next();
    // First, so nothing is stored when Keycloak does not answer.
    var url = identityProvider.authorizeUrl(state, nonce, codeVerifier);
    logins.put(
        state, new LoginState(nonce, codeVerifier, returnTo.value(), LoginBrowser.hash(browser)));
    return new LoginStarted(url, browser);
  }
}
