package com.schippernaasttilde.collab.auth.config;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.convert.DurationUnit;

/** See "Configuration" in the Auth module doc. */
@ConfigurationProperties("collab.auth")
public record AuthProperties(
    URI publicUrl,
    Path signingKeys,
    Duration accessTtl,
    Duration sessionTtl,
    String sessionEncryptionKey,
    Duration keycloakRefreshInterval,
    Duration invitationTtl,
    @DurationUnit(ChronoUnit.DAYS) Duration restoreWindow,
    Oidc oidc,
    SyncClient syncClient) {

  public record Oidc(String issuer, String clientId, String clientSecret) {}

  public record SyncClient(String id, String secretHash) {}

  /** The issuer of our own tokens. */
  public String issuer() {
    return publicUrl + "/api/v1/auth";
  }
}
