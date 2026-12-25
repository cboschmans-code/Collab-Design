package com.schippernaasttilde.collab.auth.testing;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Behaves like the Redis adapter, including the version check. */
public class InMemorySessions implements SessionRepository {

  private final Map<SessionId, Session.State> sessions = new HashMap<>();
  private final Map<RefreshTokenHash, SessionId> tokens = new HashMap<>();

  /** Runs once, just before the next save: another request that gets in between. */
  public Runnable beforeNextSave = () -> {};

  @Override
  public Optional<Session> findById(SessionId id) {
    return Optional.ofNullable(sessions.get(id)).map(Session::restore);
  }

  @Override
  public Optional<Session> findByToken(RefreshTokenHash hash) {
    return Optional.ofNullable(tokens.get(hash)).flatMap(this::findById);
  }

  @Override
  public List<Session> findByUser(UserId userId) {
    return where(it -> it.userId().equals(userId.value()));
  }

  @Override
  public List<Session> findByIdentitySession(String identitySession) {
    return where(it -> it.identitySession().equals(identitySession));
  }

  private List<Session> where(Predicate<Session.State> condition) {
    return sessions.values().stream().filter(condition).map(Session::restore).toList();
  }

  @Override
  public boolean save(Session session) {
    var interruption = beforeNextSave;
    beforeNextSave = () -> {};
    interruption.run();

    var state = session.state();
    var stored = sessions.get(session.id());
    if ((stored == null ? 0 : stored.version()) != state.version()) {
      return false;
    }
    sessions.put(
        session.id(),
        new Session.State(
            state.id(),
            state.userId(),
            state.userAgent(),
            state.identitySession(),
            state.identityToken(),
            state.identityCheckedAt(),
            state.currentHash(),
            state.currentToken(),
            state.retired(),
            state.createdAt(),
            state.lastUsedAt(),
            state.version() + 1));
    tokens.put(new RefreshTokenHash(state.currentHash()), session.id());
    return true;
  }

  @Override
  public void delete(Session session) {
    sessions.remove(session.id());
  }
}
