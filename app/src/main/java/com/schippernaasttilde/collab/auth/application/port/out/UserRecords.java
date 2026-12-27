package com.schippernaasttilde.collab.auth.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The table of users. */
public interface UserRecords {

  Optional<UserRecord> findById(UUID id);

  /**
   * Keeps others from changing this user until the transaction ends: someone can sign in from
   * several tabs at once.
   */
  Optional<UserRecord> findByIdentityForUpdate(String issuer, String subject);

  Optional<UserRecord> findByEmail(String email);

  boolean isEmailInUse(String email);

  void save(UserRecord user);
}
