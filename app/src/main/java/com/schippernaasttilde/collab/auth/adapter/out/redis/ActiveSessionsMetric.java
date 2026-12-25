package com.schippernaasttilde.collab.auth.adapter.out.redis;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every instance reports the same number, so read it with max, not sum. */
@Component
@Profile("app")
class ActiveSessionsMetric {

  private static final Logger LOG = LoggerFactory.getLogger(ActiveSessionsMetric.class);

  private final StringRedisTemplate redis;
  private final Clock clock;
  private volatile double active = Double.NaN;

  ActiveSessionsMetric(StringRedisTemplate redis, Clock clock, MeterRegistry meters) {
    this.redis = redis;
    this.clock = clock;
    Gauge.builder("auth.sessions.active", () -> active)
        .description("Sessions that have not expired")
        .register(meters);
  }

  @Scheduled(fixedDelayString = "PT5M")
  void measure() {
    try {
      var sessions = redis.opsForZSet();
      sessions.removeRangeByScore(RedisSessionRepository.ACTIVE, 0, clock.millis());
      var count = sessions.zCard(RedisSessionRepository.ACTIVE);
      active = count == null ? Double.NaN : count;
    } catch (DataAccessException e) {
      active = Double.NaN;
      LOG.debug("Cannot count the sessions", e); // CollabRedisDown covers this
    }
  }
}
