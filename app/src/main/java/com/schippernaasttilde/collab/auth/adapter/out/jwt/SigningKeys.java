package com.schippernaasttilde.collab.auth.adapter.out.jwt;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.schippernaasttilde.collab.auth.config.AuthProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.text.ParseException;
import java.util.ArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The JWK set of JWT_SIGNING_KEYS: P-256 keys, of which exactly one has {@code "active": true}. The
 * others only validate tokens that were signed before a rotation.
 */
@Component
@Profile("app")
class SigningKeys {

  private final ECKey active;
  private final JWKSet publicKeys;

  SigningKeys(AuthProperties properties, JsonMapper json) throws IOException, ParseException {
    var keys = new ArrayList<JWK>();
    var activeKeys = new ArrayList<ECKey>();
    for (var node : json.readTree(Files.readString(properties.signingKeys())).path("keys")) {
      var key = ECKey.parse(node.toString());
      if (!Curve.P_256.equals(key.getCurve()) || key.getKeyID() == null) {
        throw new IllegalStateException("Every signing key must be a P-256 key with a kid");
      }
      keys.add(key.toPublicJWK());
      if (node.path("active").asBoolean(false)) {
        activeKeys.add(key);
      }
    }
    if (activeKeys.size() != 1 || !activeKeys.getFirst().isPrivate()) {
      throw new IllegalStateException("Exactly one signing key must be active, and private");
    }
    active = activeKeys.getFirst();
    publicKeys = new JWKSet(keys);
  }

  ECKey active() {
    return active;
  }

  JWKSet publicKeys() {
    return publicKeys;
  }
}
