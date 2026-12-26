package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import java.net.URI;
import java.util.Optional;

/**
 * Keycloak. Every method throws {@link
 * com.schippernaasttilde.collab.shared.domain.DependencyUnavailable} when it does not answer.
 */
public interface IdentityProvider {

  URI authorizeUrl(String state, String nonce, String codeVerifier);

  /** Empty when the code or the ID token is not valid. */
  Optional<Identity> exchangeCode(String code, String nonce, String codeVerifier);

  /**
   * Asks whether the user may still be signed in.
   *
   * @return the token for the next time, empty when the session ended or the account is disabled
   */
  Optional<String> refresh(String refreshToken);

  /** Ends the session of this token, or does nothing when it ended before. */
  void endSession(String refreshToken);

  /** The {@code sid} of the session that ended. Empty when the token is not valid. */
  Optional<String> validateLogoutToken(String logoutToken);

  URI endSessionUrl();

  record Identity(
      IdentityLink link,
      String email,
      boolean emailVerified,
      String displayName,
      String session,
      String refreshToken) {}
}
