package com.schippernaasttilde.collab.auth.domain.repository;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.List;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

/** Outside the database transaction: what happens here stays when a use case returns a Left. */
@Repository
public interface SessionRepository {

  Optional<Session> findById(SessionId id);

  /** Also finds the session of a token that was replaced. */
  Optional<Session> findByToken(RefreshTokenHash hash);

  List<Session> findByUser(UserId userId);

  List<Session> findByIdentitySession(String identitySession);

  /**
   * Stores the session and extends its life.
   *
   * @return false, without storing anything, when it changed or ended since it was read
   */
  boolean save(Session session);

  void delete(Session session);
}
