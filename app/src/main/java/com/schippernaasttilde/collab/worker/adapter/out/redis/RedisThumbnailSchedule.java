package com.schippernaasttilde.collab.worker.adapter.out.redis;

import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.ThumbnailSchedule;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * A sorted set of canvases, with the moment that each is due. While a worker draws one, that moment
 * is its deadline. A new change overwrites it, so {@code done} sees that there is more to do.
 */
@Component
@Profile("worker")
class RedisThumbnailSchedule implements ThumbnailSchedule {

  private static final Logger LOG = LoggerFactory.getLogger(RedisThumbnailSchedule.class);
  private static final String DUE = "collab:canvas-thumbnails:due";
  private static final String STARTED = "collab:canvas-thumbnails:started:";
  private static final String FAILURES = "collab:canvas-thumbnails:failures:";

  private static final Duration AT_MOST_EVERY = Duration.ofSeconds(60);

  /** Longer than drawing one can take. */
  private static final Duration DEADLINE = Duration.ofMinutes(5);

  private static final int MAX_FAILURES = 6;

  /** KEYS due, started. ARGV canvas, now. */
  private static final RedisScript<Long> ADD =
      new DefaultRedisScript<>(
          """
          local wait = redis.call('PTTL', KEYS[2])
          return redis.call('ZADD', KEYS[1], tonumber(ARGV[2]) + math.max(wait, 0), ARGV[1])
          """,
          Long.class);

  /** KEYS due. ARGV now, deadline, prefix of started, how long. */
  private static final RedisScript<String> NEXT =
      new DefaultRedisScript<>(
          """
          local next = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1], 'LIMIT', 0, 1)[1]
          if not next then return nil end
          redis.call('ZADD', KEYS[1], ARGV[2], next)
          redis.call('SET', ARGV[3] .. next, '1', 'PX', ARGV[4])
          return next
          """,
          String.class);

  /** KEYS due. ARGV canvas, deadline, when to try again or nothing. */
  private static final RedisScript<Long> FINISH =
      new DefaultRedisScript<>(
          """
          if tonumber(redis.call('ZSCORE', KEYS[1], ARGV[1]) or 0) ~= tonumber(ARGV[2]) then
            return 0
          end
          if ARGV[3] == '' then return redis.call('ZREM', KEYS[1], ARGV[1]) end
          redis.call('ZADD', KEYS[1], ARGV[3], ARGV[1])
          return 1
          """,
          Long.class);

  private final StringRedisTemplate redis;
  private final Clock clock;

  RedisThumbnailSchedule(StringRedisTemplate redis, Clock clock) {
    this.redis = redis;
    this.clock = clock;
  }

  @Override
  public void add(DueThumbnail it) {
    var name = it.workspaceId() + ":" + it.documentId();
    orNull(() -> redis.execute(ADD, List.of(DUE, STARTED + name), name, now()));
  }

  @Override
  public Optional<Turn> next() {
    var deadline = String.valueOf(clock.millis() + DEADLINE.toMillis());
    var every = String.valueOf(AT_MOST_EVERY.toMillis());
    var name = orNull(() -> redis.execute(NEXT, List.of(DUE), now(), deadline, STARTED, every));
    if (name == null) {
      return Optional.empty();
    }
    var ids = name.split(":", 2);
    return Optional.of(
        new Turn(new DueThumbnail(UUID.fromString(ids[0]), UUID.fromString(ids[1])), deadline));
  }

  @Override
  public void done(Turn turn) {
    finish(turn, "");
    orNull(() -> redis.delete(FAILURES + name(turn)));
  }

  /** After 1, 2, 4, 8 and 16 minutes. */
  @Override
  public void failed(Turn turn) {
    var key = FAILURES + name(turn);
    var failures = orNull(() -> redis.opsForValue().increment(key));
    if (failures == null || failures >= MAX_FAILURES) {
      LOG.warn("No thumbnail of canvas {} until it changes", turn.thumbnail().documentId());
      done(turn);
      return;
    }
    orNull(() -> redis.expire(key, Duration.ofHours(1)));
    var wait = AT_MOST_EVERY.multipliedBy(1L << (failures - 1));
    finish(turn, String.valueOf(clock.millis() + wait.toMillis()));
  }

  private void finish(Turn turn, String again) {
    orNull(() -> redis.execute(FINISH, List.of(DUE), name(turn), turn.handle(), again));
  }

  private static String name(Turn it) {
    return it.thumbnail().workspaceId() + ":" + it.thumbnail().documentId();
  }

  private String now() {
    return String.valueOf(clock.millis());
  }

  private static <T> T orNull(Supplier<T> work) {
    try {
      return work.get();
    } catch (DataAccessException e) {
      LOG.warn("Thumbnails of canvases have to wait: {}", e.toString());
      return null;
    }
  }
}
