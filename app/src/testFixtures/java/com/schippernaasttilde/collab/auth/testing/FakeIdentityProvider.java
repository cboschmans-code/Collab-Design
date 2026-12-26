package com.schippernaasttilde.collab.auth.testing;

import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import java.net.URI;
import java.util.Optional;

/** Accepts each refresh token once, like a Keycloak realm that revokes used tokens. */
public class FakeIdentityProvider implements IdentityProvider {

  public boolean reachable = true;
  public boolean sessionEnded;
  public String currentToken = "idp-0";
  public int refreshes;

  /** Runs once, just before the next refresh: another request that gets in between. */
  public Runnable beforeNextRefresh = () -> {};

  @Override
  public URI authorizeUrl(String state, String nonce, String codeVerifier) {
    answer();
    return URI.create("https://idp.test/authorize?state=" + state);
  }

  @Override
  public Optional<Identity> exchangeCode(String code, String nonce, String codeVerifier) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<String> refresh(String refreshToken) {
    var interruption = beforeNextRefresh;
    beforeNextRefresh = () -> {};
    interruption.run();
    answer();
    if (sessionEnded || !refreshToken.equals(currentToken)) {
      return Optional.empty();
    }
    currentToken = "idp-" + ++refreshes;
    return Optional.of(currentToken);
  }

  @Override
  public void endSession(String refreshToken) {
    answer();
    sessionEnded = refreshToken.equals(currentToken);
  }

  @Override
  public Optional<String> validateLogoutToken(String logoutToken) {
    return Optional.empty();
  }

  @Override
  public URI endSessionUrl() {
    answer();
    return URI.create("https://idp.test/logout");
  }

  private void answer() {
    if (!reachable) {
      throw new DependencyUnavailable("Keycloak", null);
    }
  }
}
