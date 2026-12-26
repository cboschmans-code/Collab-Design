package com.schippernaasttilde.collab.auth.adapter.out.redis;

import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.RoleChanged;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tells every instance, and canvas sync, to check a user's open connections again. Runs after the
 * commit; when Redis is down, the event registry keeps the event and tries again later.
 */
@Component
class AccessChangePublisher {

  private static final String CHANNEL = "collab:auth:access-changed";

  /**
   * @param userId null for everyone in the workspace
   */
  private record AccessChange(UUID userId, UUID workspaceId) {}

  private final StringRedisTemplate redis;
  private final JsonMapper json;

  AccessChangePublisher(StringRedisTemplate redis, JsonMapper json) {
    this.redis = redis;
    this.json = json;
  }

  @TransactionalEventListener
  void on(MemberRemoved event) {
    publish(new AccessChange(event.userId(), event.workspaceId()));
  }

  @TransactionalEventListener
  void on(RoleChanged event) {
    publish(new AccessChange(event.userId(), event.workspaceId()));
  }

  @TransactionalEventListener
  void on(WorkspaceDeleted event) {
    publish(new AccessChange(null, event.workspaceId()));
  }

  private void publish(AccessChange change) {
    redis.convertAndSend(CHANNEL, json.writeValueAsString(change));
  }
}
