package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.domain.factory.TokenCipher;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;

/** Binds the tokens of a session to its id, so that they are useless in another one. */
public class SessionTokenCipher implements TokenCipher {

  private final SecretCipher cipher;

  public SessionTokenCipher(SecretCipher cipher) {
    this.cipher = cipher;
  }

  @Override
  public String encrypt(String token, SessionId session) {
    return cipher.encrypt(token, context(session));
  }

  /** Decrypting needs the same one. */
  static String context(SessionId session) {
    return session.value().toString();
  }
}
