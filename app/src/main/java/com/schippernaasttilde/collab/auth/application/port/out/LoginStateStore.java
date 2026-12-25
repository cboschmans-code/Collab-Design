package com.schippernaasttilde.collab.auth.application.port.out;

import java.util.Optional;

/** Sign-ins that are under way at Keycloak. */
public interface LoginStateStore {

  void put(String state, LoginState login);

  /** Reads and removes it, so a callback works once. */
  Optional<LoginState> take(String state);

  /**
   * @param browserHash of the login cookie of the browser that started it
   */
  record LoginState(String nonce, String codeVerifier, String returnTo, String browserHash) {}
}
