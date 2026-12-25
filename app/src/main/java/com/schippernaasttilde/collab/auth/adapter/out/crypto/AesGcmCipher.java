package com.schippernaasttilde.collab.auth.adapter.out.crypto;

import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.config.AuthProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** AES-256-GCM. The result is base64 of a random IV followed by the ciphertext and its tag. */
@Component
@Profile("app")
class AesGcmCipher implements SecretCipher {

  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKey key;
  private final SecureRandom random = new SecureRandom();

  AesGcmCipher(AuthProperties properties) {
    var bytes = Base64.getDecoder().decode(properties.sessionEncryptionKey());
    if (bytes.length != 32) {
      throw new IllegalArgumentException("SESSION_ENCRYPTION_KEY must be 32 bytes in base64");
    }
    key = new SecretKeySpec(bytes, "AES");
  }

  @Override
  public String encrypt(String secret, String context) {
    var iv = new byte[IV_BYTES];
    random.nextBytes(iv);
    var ciphertext = run(Cipher.ENCRYPT_MODE, iv, context, secret.getBytes(StandardCharsets.UTF_8));
    return Base64.getEncoder()
        .encodeToString(
            ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array());
  }

  @Override
  public String decrypt(String encrypted, String context) {
    var buffer = ByteBuffer.wrap(Base64.getDecoder().decode(encrypted));
    var iv = new byte[IV_BYTES];
    buffer.get(iv);
    var ciphertext = new byte[buffer.remaining()];
    buffer.get(ciphertext);
    return new String(run(Cipher.DECRYPT_MODE, iv, context, ciphertext), StandardCharsets.UTF_8);
  }

  private byte[] run(int mode, byte[] iv, String context, byte[] input) {
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
      cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
      return cipher.doFinal(input);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Cannot encrypt or decrypt a stored token", e);
    }
  }
}
