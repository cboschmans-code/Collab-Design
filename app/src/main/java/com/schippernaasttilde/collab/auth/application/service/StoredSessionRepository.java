package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.SessionRecords;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import java.util.List;
import java.util.Optional;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
public class StoredSessionRepository implements SessionRepository {

  private final SessionRecords records;
  private final SessionPolicy policy;

  public StoredSessionRepository(SessionRecords records, SessionPolicy policy) {
    this.records = records;
    this.policy = policy;
  }

  @Override
  public Optional<Session> findById(SessionId id) {
    return records.findById(id.value()).map(SessionRecordMapper::toDomain);
  }

  @Override
  public Optional<Session> findByToken(RefreshTokenHash hash) {
    return records.findByToken(hash.value()).map(SessionRecordMapper::toDomain);
  }

  @Override
  public List<Session> findByUser(UserId userId) {
    return records.findByUser(userId.value()).stream().map(SessionRecordMapper::toDomain).toList();
  }

  @Override
  public List<Session> findByIdentitySession(String identitySession) {
    return records.findByIdentitySession(identitySession).stream()
        .map(SessionRecordMapper::toDomain)
        .toList();
  }

  @Override
  public boolean save(Session session) {
    return records.save(SessionRecordMapper.toRecord(session), policy.timeToLive());
  }

  @Override
  public void delete(Session session) {
    records.delete(SessionRecordMapper.toRecord(session));
  }
}
