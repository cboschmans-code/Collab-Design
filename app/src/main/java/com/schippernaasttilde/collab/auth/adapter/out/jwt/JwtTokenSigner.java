package com.schippernaasttilde.collab.auth.adapter.out.jwt;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.config.AuthProperties;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Claims are defined under "Tokens" in the shared contracts doc. */
@Component
@Profile("app")
class JwtTokenSigner implements TokenSigner {

  static final String AUDIENCE = "collab";
  private static final Duration SERVICE_TOKEN_TTL = Duration.ofMinutes(5);

  private final SigningKeys keys;
  private final AuthProperties properties;
  private final Clock clock;
  private final JWSSigner signer;

  JwtTokenSigner(SigningKeys keys, AuthProperties properties, Clock clock) throws JOSEException {
    this.keys = keys;
    this.properties = properties;
    this.clock = clock;
    this.signer = new ECDSASigner(keys.active());
  }

  @Override
  public SignedToken accessToken(
      UserId userId, SessionId sessionId, String displayName, Map<UUID, WorkspaceRole> workspaces) {
    var roles = new HashMap<String, String>();
    workspaces.forEach(
        (id, role) -> roles.put(id.toString(), role.name().toLowerCase(Locale.ROOT)));
    return sign(
        new JWTClaimsSet.Builder()
            .subject(userId.value().toString())
            .claim("sid", sessionId.value().toString())
            .claim("name", displayName)
            .claim("ws", roles),
        properties.accessTtl());
  }

  @Override
  public SignedToken serviceToken(String clientId) {
    return sign(
        new JWTClaimsSet.Builder().subject("svc:" + clientId).claim("scope", "internal"),
        SERVICE_TOKEN_TTL);
  }

  @Override
  public Map<String, Object> publicKeys() {
    return keys.publicKeys().toJSONObject();
  }

  private SignedToken sign(JWTClaimsSet.Builder claims, Duration timeToLive) {
    var now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    var expiresAt = now.plus(timeToLive);
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.ES256)
                .type(JOSEObjectType.JWT)
                .keyID(keys.active().getKeyID())
                .build(),
            claims
                .issuer(properties.issuer())
                .audience(AUDIENCE)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build());
    try {
      jwt.sign(signer);
    } catch (JOSEException e) {
      throw new IllegalStateException("Cannot sign a token", e);
    }
    return new SignedToken(jwt.serialize(), expiresAt, timeToLive);
  }
}
