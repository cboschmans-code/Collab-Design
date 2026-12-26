package com.schippernaasttilde.collab.messaging.adapter.out.redis;

import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** In both roles: search in the worker module asks for readable channels too. */
@Component
class RedisPermissionCache implements PermissionCache {

  private static final Logger LOG = LoggerFactory.getLogger(RedisPermissionCache.class);
  private static final Duration TTL = Duration.ofSeconds(60);

  private final StringRedisTemplate redis;

  RedisPermissionCache(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Optional<Set<UUID>> readableChannels(UUID userId, UUID workspaceId) {
    try {
      return Optional.ofNullable(redis.opsForValue().get(key(userId, workspaceId)))
          .map(RedisPermissionCache::ids);
    } catch (DataAccessException e) {
      LOG.warn("Not using the permission cache: {}", e.toString());
      return Optional.empty();
    }
  }

  private static Set<UUID> ids(String value) {
    var ids = new LinkedHashSet<UUID>();
    for (var it : value.split(",")) {
      if (!it.isEmpty()) {
        ids.add(UUID.fromString(it));
      }
    }
    return ids;
  }

  @Override
  public void storeReadableChannels(UUID userId, UUID workspaceId, Set<UUID> channelIds) {
    var value =
        channelIds.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
    try {
      redis.opsForValue().set(key(userId, workspaceId), value, TTL);
    } catch (DataAccessException e) {
      LOG.warn("Not using the permission cache: {}", e.toString());
    }
  }

  /** When this fails, the answer is wrong for at most the minute that it lives. */
  @Override
  public void evict(UUID userId, UUID workspaceId) {
    AfterCommit.run(() -> {
      try {
        redis.delete(key(userId, workspaceId));
      } catch (DataAccessException e) {
        LOG.warn("Could not clear the permission cache: {}", e.toString());
      }
    });
  }

  private static String key(UUID userId, UUID workspaceId) {
    return "collab:perm:messaging:" + userId + ":" + workspaceId;
  }
}
