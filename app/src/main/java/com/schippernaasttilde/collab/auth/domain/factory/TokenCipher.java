package com.schippernaasttilde.collab.auth.domain.factory;

import com.schippernaasttilde.collab.auth.domain.model.SessionId;

/** Encrypts the tokens of a session. Implemented in the application layer, like a repository. */
public interface TokenCipher {

  String encrypt(String token, SessionId session);
}
