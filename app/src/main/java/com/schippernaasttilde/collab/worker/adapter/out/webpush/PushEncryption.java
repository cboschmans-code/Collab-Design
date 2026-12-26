package com.schippernaasttilde.collab.worker.adapter.out.webpush;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Encrypts a payload for one browser: RFC 8291, with the aes128gcm coding of RFC 8188. */
final class PushEncryption {

  private static final int POINT_BYTES = 65;
  private static final int NUMBER_BYTES = 32;
  private static final int SALT_BYTES = 16;
  private static final int RECORD_SIZE = 4096;
  private static final byte LAST_RECORD = 2;
  private static final SecureRandom RANDOM = new SecureRandom();

  private PushEncryption() {}

  /**
   * @param browserKey its public key, as an uncompressed point
   * @param secret that it shares with us
   */
  static byte[] encrypt(byte[] payload, byte[] browserKey, byte[] secret)
      throws GeneralSecurityException {
    var generator = KeyPairGenerator.getInstance("EC");
    generator.initialize(new ECGenParameterSpec("secp256r1"));
    var salt = new byte[SALT_BYTES];
    RANDOM.nextBytes(salt);
    return encrypt(payload, browserKey, secret, generator.generateKeyPair(), salt);
  }

  /** The key pair and the salt may be used only once. */
  static byte[] encrypt(byte[] payload, byte[] browserKey, byte[] secret, KeyPair ours, byte[] salt)
      throws GeneralSecurityException {
    var ourKey = point((ECPublicKey) ours.getPublic());
    var agreement = KeyAgreement.getInstance("ECDH");
    agreement.init(ours.getPrivate());
    agreement.doPhase(publicKey(browserKey), true);
    var keyMaterial =
        derive(
            secret,
            agreement.generateSecret(),
            join(ascii("WebPush: info\0"), browserKey, ourKey),
            32);
    var key = derive(salt, keyMaterial, ascii("Content-Encoding: aes128gcm\0"), 16);
    var nonce = derive(salt, keyMaterial, ascii("Content-Encoding: nonce\0"), 12);

    var cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
    var encrypted = cipher.doFinal(join(payload, new byte[] {LAST_RECORD}));
    var header =
        ByteBuffer.allocate(SALT_BYTES + Integer.BYTES + 1)
            .put(salt)
            .putInt(RECORD_SIZE)
            .put((byte) POINT_BYTES)
            .array();
    return join(header, ourKey, encrypted);
  }

  private static byte[] derive(byte[] salt, byte[] material, byte[] info, int length)
      throws GeneralSecurityException {
    return KDF.getInstance("HKDF-SHA256")
        .deriveData(
            HKDFParameterSpec.ofExtract().addSalt(salt).addIKM(material).thenExpand(info, length));
  }

  static ECPublicKey publicKey(byte[] point) throws GeneralSecurityException {
    if (point.length != POINT_BYTES || point[0] != 4) {
      throw new GeneralSecurityException("Not an uncompressed point");
    }
    var curve = AlgorithmParameters.getInstance("EC");
    curve.init(new ECGenParameterSpec("secp256r1"));
    return (ECPublicKey)
        KeyFactory.getInstance("EC")
            .generatePublic(
                new ECPublicKeySpec(
                    new ECPoint(
                        new BigInteger(1, point, 1, NUMBER_BYTES),
                        new BigInteger(1, point, 1 + NUMBER_BYTES, NUMBER_BYTES)),
                    curve.getParameterSpec(ECParameterSpec.class)));
  }

  static byte[] point(ECPublicKey key) {
    var point = new byte[POINT_BYTES];
    point[0] = 4;
    write(key.getW().getAffineX(), point, 1);
    write(key.getW().getAffineY(), point, 1 + NUMBER_BYTES);
    return point;
  }

  /** With zeros in front, and without the sign byte that BigInteger may add. */
  private static void write(BigInteger number, byte[] to, int offset) {
    var bytes = number.toByteArray();
    int length = Math.min(bytes.length, NUMBER_BYTES);
    System.arraycopy(bytes, bytes.length - length, to, offset + NUMBER_BYTES - length, length);
  }

  private static byte[] ascii(String text) {
    return text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  }

  private static byte[] join(byte[]... parts) {
    var out = new java.io.ByteArrayOutputStream();
    for (var it : parts) {
      out.writeBytes(it);
    }
    return out.toByteArray();
  }
}
