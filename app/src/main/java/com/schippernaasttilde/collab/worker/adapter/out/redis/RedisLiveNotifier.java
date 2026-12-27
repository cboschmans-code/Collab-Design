package com.schippernaasttilde.collab.worker.adapter.out.redis;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.out.notify.LiveNotifier;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecord;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("worker")
class RedisLiveNotifier implements LiveNotifier {

  private static final Logger LOG = LoggerFactory.getLogger(RedisLiveNotifier.class);

  /** The envelope of every live event, see the Messaging doc. */
  private record Envelope(String type, UUID id, Instant ts, Object data) {}

  private final StringRedisTemplate redis;
  private final JsonMapper json;
  private final IdGenerator ids;
  private final Clock clock;

  RedisLiveNotifier(StringRedisTemplate redis, JsonMapper json, IdGenerator ids, Clock clock) {
    this.redis = redis;
    this.json = json;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public void notified(List<NotificationRecord> notifications) {
    try {
      for (var it : notifications) {
        redis.convertAndSend(
            "collab:chat:user:" + it.userId(),
            json.writeValueAsString(
                new Envelope("notification.created", ids.next(), clock.instant(), data(it))));
      }
    } catch (DataAccessException e) {
      LOG.warn("Could not update the bell: {}", e.toString());
    }
  }

  private static com.schippernaasttilde.contracts.worker.model.Notification data(
      NotificationRecord it) {
    return new com.schippernaasttilde.contracts.worker.model.Notification(
        it.id(),
        it.workspaceId(),
        com.schippernaasttilde.contracts.worker.model.NotificationKind.valueOf(it.kind()),
        it.title(),
        it.body(),
        it.link(),
        it.createdAt());
  }
}
