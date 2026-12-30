package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.BackchannelLogoutUseCase;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import io.vavr.control.Either;

public class BackchannelLogoutHandler implements BackchannelLogoutUseCase {

  private final SessionRepository sessions;
  private final IdentityProvider identityProvider;
  private final SessionEnding ending;

  public BackchannelLogoutHandler(
      SessionRepository sessions, IdentityProvider identityProvider, SessionEnding ending) {
    this.sessions = sessions;
    this.identityProvider = identityProvider;
    this.ending = ending;
  }

  @Override
  public Either<AuthFailure, Void> handle(BackchannelLogout command) {
    var identitySession = identityProvider.validateLogoutToken(command.logoutToken());
    if (identitySession.isEmpty()) {
      return Either.left(new AuthFailure.InvalidLogoutToken());
    }
    sessions
        .findByIdentitySession(identitySession.get())
        .forEach(session -> ending.end(session, "Keycloak session ended"));
    return Either.right(null);
  }
}
