package com.schippernaasttilde.collab.auth.adapter.out.redis;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * The keys are listed in the shared contracts doc. Keep Redis transaction support off: ending a
 * session has to survive a use case that returns a Left.
 */
@Component
@Profile("app")
class RedisSessionRepository implements SessionRepository {

  static final String ACTIVE = "collab:auth:active-sessions";

  /**
   * Stores everything or nothing, and only when the version is still the one that was read. KEYS:
   * session, refresh token, sessions of the user, sessions of the Keycloak session, active
   * sessions. ARGV: version read, ttl in ms, session id, expiry in ms, then the hash fields.
   */
  private static final RedisScript<Long> SAVE =
      RedisScript.of(
          """
          local version = redis.call('HGET', KEYS[1], 'version') or '0'
          if version ~= ARGV[1] then return 0 end
          redis.call('DEL', KEYS[1])
          for i = 5, #ARGV, 2 do redis.call('HSET', KEYS[1], ARGV[i], ARGV[i + 1]) end
          redis.call('PEXPIRE', KEYS[1], ARGV[2])
          redis.call('SET', KEYS[2], ARGV[3], 'PX', ARGV[2])
          for i = 3, 4 do
            redis.call('SADD', KEYS[i], ARGV[3])
            redis.call('PEXPIRE', KEYS[i], ARGV[2])
          end
          redis.call('ZADD', KEYS[5], ARGV[4], ARGV[3])
          return 1
          """,
          Long.class);

  private final StringRedisTemplate redis;
  private final HashOperations<String, String, String> hashes;
  private final SessionPolicy policy;
  private final Clock clock;

  RedisSessionRepository(StringRedisTemplate redis, SessionPolicy policy, Clock clock) {
    this.redis = redis;
    this.hashes = redis.opsForHash();
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Optional<Session> findById(SessionId id) {
    return find(id.value().toString());
  }

  @Override
  public Optional<Session> findByToken(RefreshTokenHash hash) {
    return Optional.ofNullable(redis.opsForValue().get(tokenKey(hash.value()))).flatMap(this::find);
  }

  @Override
  public List<Session> findByUser(UserId userId) {
    return findAll(userKey(userId.value()));
  }

  @Override
  public List<Session> findByIdentitySession(String identitySession) {
    return findAll(identityKey(identitySession));
  }

  @Override
  public boolean save(Session session) {
    var state = session.state();
    var ttl = policy.timeToLive();
    var args = new ArrayList<String>();
    args.add(Long.toString(state.version()));
    args.add(Long.toString(ttl.toMillis()));
    args.add(state.id().toString());
    args.add(Long.toString(clock.instant().plus(ttl).toEpochMilli()));
    toHash(state)
        .forEach((field, value) -> {
          args.add(field);
          args.add(value);
        });
    var stored =
        redis.execute(
            SAVE,
            List.of(
                sessionKey(state.id().toString()),
                tokenKey(state.currentHash()),
                userKey(state.userId()),
                identityKey(state.identitySession()),
                ACTIVE),
            args.toArray());
    return Objects.equals(stored, 1L);
  }

  /** Keys of replaced tokens stay until they expire. They lead nowhere now. */
  @Override
  public void delete(Session session) {
    var state = session.state();
    var id = state.id().toString();
    redis.delete(List.of(sessionKey(id), tokenKey(state.currentHash())));
    redis.opsForSet().remove(userKey(state.userId()), id);
    redis.opsForSet().remove(identityKey(state.identitySession()), id);
    redis.opsForZSet().remove(ACTIVE, id);
  }

  private List<Session> findAll(String indexKey) {
    var ids = redis.opsForSet().members(indexKey);
    var found = new ArrayList<Session>();
    for (var id : ids == null ? List.<String>of() : ids) {
      // A session that expired is still in the index.
      find(id).ifPresentOrElse(found::add, () -> redis.opsForSet().remove(indexKey, id));
    }
    return found;
  }

  private Optional<Session> find(String id) {
    var hash = hashes.entries(sessionKey(id));
    return hash.isEmpty()
        ? Optional.empty()
        : Optional.of(Session.restore(toState(UUID.fromString(id), hash)));
  }

  private static Map<String, String> toHash(Session.State state) {
    var hash = new LinkedHashMap<String, String>();
    hash.put("version", Long.toString(state.version() + 1));
    hash.put("userId", state.userId().toString());
    hash.put("createdAt", millis(state.createdAt()));
    hash.put("lastUsedAt", millis(state.lastUsedAt()));
    if (state.userAgent() != null) {
      hash.put("userAgent", state.userAgent());
    }
    hash.put("idpSid", state.identitySession());
    hash.put("idpToken", state.identityToken());
    hash.put("idpCheckedAt", millis(state.identityCheckedAt()));
    hash.put("tokenHash", state.currentHash());
    hash.put("token", state.currentToken());
    state.retired().forEach((retired, at) -> hash.put("retired:" + retired, millis(at)));
    return hash;
  }

  private static Session.State toState(UUID id, Map<String, String> hash) {
    var retired = new LinkedHashMap<String, Instant>();
    hash.forEach((field, value) -> {
      if (field.startsWith("retired:")) {
        retired.put(field.substring("retired:".length()), instant(value));
      }
    });
    return new Session.State(
        id,
        UUID.fromString(hash.get("userId")),
        hash.get("userAgent"),
        hash.get("idpSid"),
        hash.get("idpToken"),
        instant(hash.get("idpCheckedAt")),
        hash.get("tokenHash"),
        hash.get("token"),
        retired,
        instant(hash.get("createdAt")),
        instant(hash.get("lastUsedAt")),
        Long.parseLong(hash.get("version")));
  }

  private static String millis(Instant instant) {
    return Long.toString(instant.toEpochMilli());
  }

  private static Instant instant(String millis) {
    return Instant.ofEpochMilli(Long.parseLong(millis));
  }

  private static String sessionKey(String id) {
    return "collab:auth:session:" + id;
  }

  private static String tokenKey(String hash) {
    return "collab:auth:refresh:" + hash;
  }

  private static String userKey(UUID userId) {
    return "collab:auth:user-sessions:" + userId;
  }

  private static String identityKey(String identitySession) {
    return "collab:auth:idp-sessions:" + identitySession;
  }
}
