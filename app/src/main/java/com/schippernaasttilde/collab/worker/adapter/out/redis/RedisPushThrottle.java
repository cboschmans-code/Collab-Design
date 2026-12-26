package com.schippernaasttilde.collab.worker.adapter.out.redis;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushThrottle;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class RedisPushThrottle implements PushThrottle {

  private static final Logger LOG = LoggerFactory.getLogger(RedisPushThrottle.class);
  private static final Duration WINDOW = Duration.ofSeconds(30);

  /** Nothing is sent when it is older than this. */
  private static final Duration REMEMBER = Duration.ofHours(1);

  private final StringRedisTemplate redis;

  RedisPushThrottle(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public boolean claim(UUID userId, UUID containerId, UUID notificationId) {
    var key = "collab:push:throttle:" + userId + ":" + containerId;
    return orElse(
        true,
        () ->
            Boolean.TRUE.equals(
                    redis.opsForValue().setIfAbsent(key, notificationId.toString(), WINDOW))
                || notificationId.toString().equals(redis.opsForValue().get(key)));
  }

  @Override
  public boolean isDelivered(UUID notificationId, UUID subscriptionId) {
    return orElse(
        false,
        () ->
            Boolean.TRUE.equals(
                redis.opsForSet().isMember(key(notificationId), subscriptionId.toString())));
  }

  @Override
  public void delivered(UUID notificationId, UUID subscriptionId) {
    orElse(
        false,
        () -> {
          redis.opsForSet().add(key(notificationId), subscriptionId.toString());
          return redis.expire(key(notificationId), REMEMBER);
        });
  }

  private static String key(UUID notificationId) {
    return "collab:push:delivered:" + notificationId;
  }

  private static boolean orElse(boolean fallback, Supplier<Boolean> work) {
    try {
      return Boolean.TRUE.equals(work.get());
    } catch (DataAccessException e) {
      LOG.warn("Pushes are not throttled: {}", e.toString());
      return fallback;
    }
  }
}
