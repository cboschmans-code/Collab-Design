package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.RefreshToken;
import java.time.Duration;
import org.springframework.http.ResponseCookie;

/** All of them only go to the auth endpoints, and scripts cannot read them. */
final class AuthCookies {

  private AuthCookies() {}

  static ResponseCookie refresh(RefreshToken token) {
    return cookie("collab_refresh", token.value(), token.timeToLive(), "Strict");
  }

  static ResponseCookie clearRefresh() {
    return cookie("collab_refresh", "", Duration.ZERO, "Strict");
  }

  /** Lax, because Keycloak's redirect to the callback comes from another site. */
  static ResponseCookie login(String browser) {
    return cookie("collab_login", browser, Duration.ofMinutes(10), "Lax");
  }

  private static ResponseCookie cookie(String name, String value, Duration age, String sameSite) {
    return ResponseCookie.from(name, value)
        .httpOnly(true)
        .secure(true)
        .sameSite(sameSite)
        .path("/api/v1/auth")
        .maxAge(age)
        .build();
  }
}
