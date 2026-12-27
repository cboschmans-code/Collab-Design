package com.schippernaasttilde.collab.auth.adapter.out.redis;

import com.schippernaasttilde.collab.auth.application.port.out.SessionRecord;
import com.schippernaasttilde.collab.auth.application.port.out.SessionRecords;
import java.time.Clock;
import java.time.Duration;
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
class RedisSessionRecords implements SessionRecords {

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
  private final Clock clock;

  RedisSessionRecords(StringRedisTemplate redis, Clock clock) {
    this.redis = redis;
    this.hashes = redis.opsForHash();
    this.clock = clock;
  }

  @Override
  public Optional<SessionRecord> findById(UUID id) {
    return find(id.toString());
  }

  @Override
  public Optional<SessionRecord> findByToken(String hash) {
    return Optional.ofNullable(redis.opsForValue().get(tokenKey(hash))).flatMap(this::find);
  }

  @Override
  public List<SessionRecord> findByUser(UUID userId) {
    return findAll(userKey(userId));
  }

  @Override
  public List<SessionRecord> findByIdentitySession(String identitySession) {
    return findAll(identityKey(identitySession));
  }

  @Override
  public boolean save(SessionRecord session, Duration timeToLive) {
    var args = new ArrayList<String>();
    args.add(Long.toString(session.version()));
    args.add(Long.toString(timeToLive.toMillis()));
    args.add(session.id().toString());
    args.add(Long.toString(clock.instant().plus(timeToLive).toEpochMilli()));
    toHash(session)
        .forEach((field, value) -> {
          args.add(field);
          args.add(value);
        });
    var stored =
        redis.execute(
            SAVE,
            List.of(
                sessionKey(session.id().toString()),
                tokenKey(session.currentHash()),
                userKey(session.userId()),
                identityKey(session.identitySession()),
                ACTIVE),
            args.toArray());
    return Objects.equals(stored, 1L);
  }

  /** Keys of replaced tokens stay until they expire. They lead nowhere now. */
  @Override
  public void delete(SessionRecord session) {
    var id = session.id().toString();
    redis.delete(List.of(sessionKey(id), tokenKey(session.currentHash())));
    redis.opsForSet().remove(userKey(session.userId()), id);
    redis.opsForSet().remove(identityKey(session.identitySession()), id);
    redis.opsForZSet().remove(ACTIVE, id);
  }

  private List<SessionRecord> findAll(String indexKey) {
    var ids = redis.opsForSet().members(indexKey);
    var found = new ArrayList<SessionRecord>();
    for (var id : ids == null ? List.<String>of() : ids) {
      // A session that expired is still in the index.
      find(id).ifPresentOrElse(found::add, () -> redis.opsForSet().remove(indexKey, id));
    }
    return found;
  }

  private Optional<SessionRecord> find(String id) {
    var hash = hashes.entries(sessionKey(id));
    return hash.isEmpty() ? Optional.empty() : Optional.of(toRecord(UUID.fromString(id), hash));
  }

  private static Map<String, String> toHash(SessionRecord session) {
    var hash = new LinkedHashMap<String, String>();
    hash.put("version", Long.toString(session.version() + 1));
    hash.put("userId", session.userId().toString());
    hash.put("createdAt", millis(session.createdAt()));
    hash.put("lastUsedAt", millis(session.lastUsedAt()));
    if (session.userAgent() != null) {
      hash.put("userAgent", session.userAgent());
    }
    hash.put("idpSid", session.identitySession());
    hash.put("idpToken", session.identityToken());
    hash.put("idpCheckedAt", millis(session.identityCheckedAt()));
    hash.put("tokenHash", session.currentHash());
    hash.put("token", session.currentToken());
    session.retired().forEach((retired, at) -> hash.put("retired:" + retired, millis(at)));
    return hash;
  }

  private static SessionRecord toRecord(UUID id, Map<String, String> hash) {
    var retired = new LinkedHashMap<String, Instant>();
    hash.forEach((field, value) -> {
      if (field.startsWith("retired:")) {
        retired.put(field.substring("retired:".length()), instant(value));
      }
    });
    return new SessionRecord(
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
