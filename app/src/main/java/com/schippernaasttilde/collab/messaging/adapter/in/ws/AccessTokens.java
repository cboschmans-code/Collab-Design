package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import com.schippernaasttilde.collab.shared.security.CurrentUser;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.stereotype.Component;

/** Reads the token of a STOMP frame. */
@Component
@Profile("app")
class AccessTokens {

  /**
   * @param workspaces where the user was a member when the token was made
   */
  record Caller(UUID userId, Set<UUID> workspaces, Instant expiresAt) {}

  private static final String BEARER = "Bearer ";

  private final JwtDecoder decoder;

  AccessTokens(JwtDecoder decoder) {
    this.decoder = decoder;
  }

  Caller fromHeader(String authorization) {
    if (authorization == null || !authorization.startsWith(BEARER)) {
      throw new StompRefusal("UNAUTHENTICATED");
    }
    return read(authorization.substring(BEARER.length()));
  }

  Caller read(String token) {
    Jwt jwt;
    try {
      jwt = decoder.decode(token);
    } catch (JwtValidationException e) {
      var expired = e.getErrors().stream().anyMatch(it -> it.getDescription().contains("expired"));
      throw new StompRefusal(expired ? "TOKEN_EXPIRED" : "UNAUTHENTICATED");
    } catch (JwtException e) {
      throw new StompRefusal("UNAUTHENTICATED");
    }
    if (jwt.getClaimAsString("scope") != null) {
      throw new StompRefusal("UNAUTHENTICATED"); // a service token
    }
    var user = CurrentUser.from(jwt);
    return new Caller(user.id(), user.workspaces().keySet(), jwt.getExpiresAt());
  }
}
