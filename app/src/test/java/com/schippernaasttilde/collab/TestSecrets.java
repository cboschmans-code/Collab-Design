package com.schippernaasttilde.collab;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jose.util.JSONObjectUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Keys that exist only while the tests run, so that none have to be in the repository. */
public final class TestSecrets {

  private static final ECKey ACTIVE = newKey("test-active");
  private static final ECKey RETIRED = newKey("test-retired");

  /** The settings of the app that hold keys. The same for all tests of a run. */
  static final Map<String, String> SETTINGS = settings();

  private TestSecrets() {}

  /**
   * @param keyId {@code test-active} or {@code test-retired}
   */
  public static ECKey signingKey(String keyId) {
    return new JWKSet(List.of(ACTIVE, RETIRED)).getKeyByKeyId(keyId).toECKey();
  }

  private static Map<String, String> settings() {
    var encryptionKey = new byte[32];
    new SecureRandom().nextBytes(encryptionKey);
    var vapid = newKey("vapid");
    var point =
        ByteBuffer.allocate(65)
            .put((byte) 4) // uncompressed
            .put(vapid.getX().decode())
            .put(vapid.getY().decode())
            .array();
    return Map.of(
        "JWT_SIGNING_KEYS", signingKeysFile().toString(),
        "SESSION_ENCRYPTION_KEY", Base64.getEncoder().encodeToString(encryptionKey),
        "VAPID_PUBLIC_KEY", Base64URL.encode(point).toString(),
        "VAPID_PRIVATE_KEY", vapid.getD().toString());
  }

  private static Path signingKeysFile() {
    var active = ACTIVE.toJSONObject();
    active.put("active", true);
    var json =
        JSONObjectUtils.toJSONString(Map.of("keys", List.of(active, RETIRED.toJSONObject())));
    try {
      var file = Files.createTempFile("jwt-signing-keys", ".json");
      file.toFile().deleteOnExit();
      return Files.writeString(file, json);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static ECKey newKey(String id) {
    try {
      return new ECKeyGenerator(Curve.P_256).keyID(id).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }
}
