package com.schippernaasttilde.collab.shared.security;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Who is calling, from the validated access token.
 *
 * @param workspaces role by workspace id, in lower case as in the token. Up to 10 minutes old, so
 *     check the database before a write.
 */
public record CurrentUser(
    UUID id, UUID sessionId, String displayName, Map<UUID, String> workspaces) {

  /** Only for requests that need a signed-in user; the security configuration sees to that. */
  public static CurrentUser get() {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken token) {
      return from(token.getToken());
    }
    throw new IllegalStateException("This request has no signed-in user");
  }

  public static CurrentUser from(Jwt token) {
    var roles = new java.util.HashMap<UUID, String>();
    token
        .getClaimAsMap("ws")
        .forEach((id, role) -> roles.put(UUID.fromString(id), String.valueOf(role)));
    return new CurrentUser(
        UUID.fromString(token.getSubject()),
        UUID.fromString(token.getClaimAsString("sid")),
        token.getClaimAsString("name"),
        Map.copyOf(roles));
  }
}
