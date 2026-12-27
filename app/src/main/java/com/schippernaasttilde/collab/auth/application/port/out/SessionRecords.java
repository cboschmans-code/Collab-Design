package com.schippernaasttilde.collab.auth.application.port.out;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The sessions in Redis. Outside the database transaction. */
public interface SessionRecords {

  Optional<SessionRecord> findById(UUID id);

  /** Also finds the session of a token that was replaced. */
  Optional<SessionRecord> findByToken(String hash);

  List<SessionRecord> findByUser(UUID userId);

  List<SessionRecord> findByIdentitySession(String identitySession);

  /**
   * Stores the session, under the next version.
   *
   * @param timeToLive after which it ends, unless it is saved again
   * @return false, without storing anything, when it changed or ended since it was read
   */
  boolean save(SessionRecord session, Duration timeToLive);

  void delete(SessionRecord session);
}
