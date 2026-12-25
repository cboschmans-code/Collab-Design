package com.schippernaasttilde.collab.auth.application.service;

import java.security.SecureRandom;
import java.util.Base64;

/** Values nobody can guess: 256 random bits, safe in URLs and cookies. */
final class RandomTokens {

  private static final SecureRandom RANDOM = new SecureRandom();

  private RandomTokens() {}

  static String next() {
    var bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
