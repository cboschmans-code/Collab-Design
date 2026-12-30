package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.net.URI;
import java.util.Optional;

/**
 * Also succeeds without a session. Returns where to sign out of Keycloak, empty when it does not
 * answer.
 */
@UseCase
public interface LogoutUseCase {

  Optional<URI> handle(Logout command);

  /**
   * @param token null when the browser has none
   */
  record Logout(String token) {

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "Logout[...]";
    }
  }
}
