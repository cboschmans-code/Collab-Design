package com.schippernaasttilde.collab.auth.application.port.out;

/** Encrypts tokens before they are stored. */
public interface SecretCipher {

  /**
   * @param context what the secret belongs to; decrypting needs the same value
   */
  String encrypt(String secret, String context);

  String decrypt(String encrypted, String context);
}
