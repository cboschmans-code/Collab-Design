package com.schippernaasttilde.collab.worker.adapter.out.webpush;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.schippernaasttilde.collab.worker.config.PushProperties;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Tells push services who we are: RFC 8292. */
@Component
@Profile("worker")
class VapidTokens {

  private static final Duration LIFETIME = Duration.ofHours(12);

  private final String publicKey;
  private final String subject;
  private final ECDSASigner signer;
  private final Clock clock;

  VapidTokens(PushProperties properties, Clock clock) {
    this.publicKey = properties.publicKey();
    this.subject = properties.subject();
    this.clock = clock;
    try {
      var point = PushEncryption.publicKey(Base64.getUrlDecoder().decode(publicKey));
      var key =
          new ECKey.Builder(Curve.P_256, point)
              .d(Base64URL.encode(Base64.getUrlDecoder().decode(properties.privateKey())))
              .build();
      signer = new ECDSASigner(key);
      if (!sign("https://localhost").verify(new ECDSAVerifier(key.toPublicJWK()))) {
        throw new IllegalStateException("VAPID_PUBLIC_KEY and VAPID_PRIVATE_KEY are not a pair");
      }
    } catch (GeneralSecurityException | JOSEException | IllegalArgumentException e) {
      throw new IllegalStateException("The VAPID keys are not usable", e);
    }
  }

  /** The value of the Authorization header. */
  String authorization(URI endpoint) throws JOSEException {
    var origin = endpoint.getScheme() + "://" + endpoint.getAuthority();
    return "vapid t=" + sign(origin).serialize() + ", k=" + publicKey;
  }

  private SignedJWT sign(String audience) throws JOSEException {
    var token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(),
            new JWTClaimsSet.Builder()
                .audience(audience)
                .expirationTime(Date.from(clock.instant().plus(LIFETIME)))
                .subject(subject)
                .build());
    token.sign(signer);
    return token;
  }
}
