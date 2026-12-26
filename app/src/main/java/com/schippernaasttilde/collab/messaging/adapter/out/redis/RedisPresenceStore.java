package com.schippernaasttilde.collab.messaging.adapter.out.redis;

import com.schippernaasttilde.collab.messaging.application.port.out.PresenceStore;
import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class RedisPresenceStore implements PresenceStore {

  private static final Logger LOG = LoggerFactory.getLogger(RedisPresenceStore.class);
  private static final String USER = "collab:presence:user:";
  private static final String WORKSPACE = "collab:presence:ws:";
  private static final String WORKSPACES = "collab:presence:workspaces";
  private static final Duration TTL = Duration.ofSeconds(60);

  /** Reads and removes in one step, so that a heartbeat in between is not lost. */
  @SuppressWarnings("unchecked")
  private static final RedisScript<List<String>> REMOVE_STALE =
      (RedisScript<List<String>>)
          (RedisScript<?>)
              RedisScript.of(
                  """
                  local gone = redis.call('zrangebyscore', KEYS[1], '-inf', ARGV[1])
                  redis.call('zremrangebyscore', KEYS[1], '-inf', ARGV[1])
                  if redis.call('exists', KEYS[1]) == 0 then
                    redis.call('srem', KEYS[2], ARGV[2])
                  end
                  return gone
                  """,
                  List.class);

  private final StringRedisTemplate redis;

  RedisPresenceStore(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Collection<UUID> seen(
      UUID userId, Collection<UUID> workspaceIds, PresenceView.Status status, Instant now) {
    try {
      var before =
          redis.opsForValue().getAndSet(USER + userId, status.name().toLowerCase(Locale.ROOT));
      redis.expire(USER + userId, TTL);
      var changed = !status.name().equalsIgnoreCase(before);
      var news = new ArrayList<UUID>();
      for (var workspace : workspaceIds) {
        var added =
            redis.opsForZSet().add(WORKSPACE + workspace, userId.toString(), now.toEpochMilli());
        if (changed || Boolean.TRUE.equals(added)) {
          news.add(workspace);
        }
        redis.opsForSet().add(WORKSPACES, workspace.toString());
      }
      return news;
    } catch (DataAccessException e) {
      LOG.warn("Presence is paused: {}", e.toString());
      return List.of();
    }
  }

  @Override
  public List<PresenceView> online(UUID workspaceId, Instant seenAfter) {
    try {
      var users =
          List.copyOf(
              redis
                  .opsForZSet()
                  .rangeByScore(
                      WORKSPACE + workspaceId, seenAfter.toEpochMilli(), Double.MAX_VALUE));
      if (users.isEmpty()) {
        return List.of();
      }
      var statuses = redis.opsForValue().multiGet(users.stream().map(it -> USER + it).toList());
      var online = new ArrayList<PresenceView>();
      for (int i = 0; i < users.size(); i++) {
        if (statuses.get(i) != null) {
          online.add(
              new PresenceView(
                  UUID.fromString(users.get(i)),
                  PresenceView.Status.valueOf(statuses.get(i).toUpperCase(Locale.ROOT))));
        }
      }
      return online;
    } catch (DataAccessException e) {
      LOG.warn("Presence is paused: {}", e.toString());
      return List.of();
    }
  }

  @Override
  public Map<UUID, List<UUID>> removeStale(Instant seenBefore) {
    var gone = new HashMap<UUID, List<UUID>>();
    try {
      for (var workspace : redis.opsForSet().members(WORKSPACES)) {
        var users =
            redis.execute(
                REMOVE_STALE,
                List.of(WORKSPACE + workspace, WORKSPACES),
                String.valueOf(seenBefore.toEpochMilli()),
                workspace);
        if (!users.isEmpty()) {
          gone.put(UUID.fromString(workspace), users.stream().map(UUID::fromString).toList());
        }
      }
    } catch (DataAccessException e) {
      LOG.warn("Presence is paused: {}", e.toString());
    }
    return gone;
  }
}
