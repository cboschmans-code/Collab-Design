package com.schippernaasttilde.collab.auth.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.jmolecules.ddd.annotation.ValueObject;

/** SHA-256 of a refresh token. Enough for a random 256-bit value, which nobody can guess. */
@ValueObject
public record RefreshTokenHash(String value) {

  public static RefreshTokenHash of(String token) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      return new RefreshTokenHash(
          HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8))));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e); // every Java runtime has SHA-256
    }
  }
}
