package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.LogoutUseCase;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import java.net.URI;
import java.util.Optional;

public class LogoutHandler implements LogoutUseCase {

  private final SessionRepository sessions;
  private final IdentityProvider identityProvider;
  private final SessionEnding ending;

  public LogoutHandler(
      SessionRepository sessions, IdentityProvider identityProvider, SessionEnding ending) {
    this.sessions = sessions;
    this.identityProvider = identityProvider;
    this.ending = ending;
  }

  @Override
  public Optional<URI> handle(Logout command) {
    if (command.token() != null && !command.token().isBlank()) {
      sessions
          .findByToken(RefreshTokenHash.of(command.token()))
          .ifPresent(session -> ending.end(session, "signed out"));
    }
    try {
      return Optional.of(identityProvider.endSessionUrl());
    } catch (DependencyUnavailable e) {
      return Optional.empty();
    }
  }
}
