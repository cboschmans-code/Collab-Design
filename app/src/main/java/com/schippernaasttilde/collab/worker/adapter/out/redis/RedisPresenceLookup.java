package com.schippernaasttilde.collab.worker.adapter.out.redis;

import com.schippernaasttilde.collab.worker.application.port.out.notify.PresenceLookup;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Reads what the messaging module keeps. */
@Component
@Profile("worker")
class RedisPresenceLookup implements PresenceLookup {

  private static final Logger LOG = LoggerFactory.getLogger(RedisPresenceLookup.class);

  private final StringRedisTemplate redis;

  RedisPresenceLookup(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Set<UUID> away(Set<UUID> userIds) {
    var users = List.copyOf(userIds);
    try {
      var statuses =
          redis
              .opsForValue()
              .multiGet(users.stream().map(it -> "collab:presence:user:" + it).toList());
      var away = new HashSet<UUID>();
      for (int i = 0; i < users.size(); i++) {
        if (!"online".equals(statuses.get(i))) {
          away.add(users.get(i));
        }
      }
      return away;
    } catch (DataAccessException e) {
      LOG.warn("Presence is unknown: {}", e.toString());
      return userIds;
    }
  }
}
