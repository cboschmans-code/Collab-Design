package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RevokeSessionUseCase;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import io.vavr.control.Either;

public class RevokeSessionHandler implements RevokeSessionUseCase {

  private final SessionRepository sessions;
  private final IdentityProvider identityProvider;
  private final SecretCipher cipher;
  private final SessionEnding ending;

  public RevokeSessionHandler(
      SessionRepository sessions,
      IdentityProvider identityProvider,
      SecretCipher cipher,
      SessionEnding ending) {
    this.sessions = sessions;
    this.identityProvider = identityProvider;
    this.cipher = cipher;
    this.ending = ending;
  }

  @Override
  public Either<AuthFailure, Void> handle(RevokeSession command) {
    var session =
        sessions
            .findById(new SessionId(command.sessionId()))
            .filter(it -> it.userId().value().equals(command.userId()));
    if (session.isEmpty()) {
      return Either.left(new AuthFailure.NotFound());
    }
    // Or that browser would be signed in again at its next visit, without a password.
    identityProvider.endSession(
        cipher.decrypt(
            session.get().encryptedIdentityToken(),
            SessionTokenCipher.context(session.get().id())));
    ending.end(session.get(), "revoked by the user");
    return Either.right(null);
  }
}
