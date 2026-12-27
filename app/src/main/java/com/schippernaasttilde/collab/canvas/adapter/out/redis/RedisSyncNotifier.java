package com.schippernaasttilde.collab.canvas.adapter.out.redis;

import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The channels are in the Canvas module doc. When a message is lost, canvas sync finds out the next
 * time it checks access: at the latest when the token is refreshed.
 */
@Component
@Profile("app")
class RedisSyncNotifier implements SyncNotifier {

  private static final Logger LOG = LoggerFactory.getLogger(RedisSyncNotifier.class);
  private static final String PERMISSIONS_CHANGED = "collab:canvas:permissions-changed";
  private static final String DOCUMENT_EVENTS = "collab:canvas:document-events";
  private static final String COLLABORATION_CHANGED = "collab:canvas:collab-flag-changed";

  /**
   * @param userIds null for everyone
   */
  private record PermissionsChanged(UUID documentId, List<UUID> userIds) {}

  private record DocumentEvent(String type, UUID documentId, Map<String, Object> data) {}

  private record CollaborationChanged(UUID workspaceId, boolean enabled) {}

  private final StringRedisTemplate redis;
  private final JsonMapper json;

  RedisSyncNotifier(StringRedisTemplate redis, JsonMapper json) {
    this.redis = redis;
    this.json = json;
  }

  @Override
  public void accessChanged(UUID documentId, Set<UUID> users) {
    var ids = List.copyOf(users);
    send(PERMISSIONS_CHANGED, new PermissionsChanged(documentId, ids));
  }

  @Override
  public void accessChangedForEveryone(UUID documentId) {
    send(PERMISSIONS_CHANGED, new PermissionsChanged(documentId, null));
  }

  @Override
  public void renamed(UUID documentId, String title) {
    send(
        DOCUMENT_EVENTS, new DocumentEvent("document.renamed", documentId, Map.of("title", title)));
  }

  @Override
  public void deleted(UUID documentId) {
    send(DOCUMENT_EVENTS, new DocumentEvent("document.deleted", documentId, Map.of()));
  }

  @Override
  public void commentChanged(UUID documentId, UUID threadId) {
    send(
        DOCUMENT_EVENTS,
        new DocumentEvent("comment.changed", documentId, Map.of("threadId", threadId)));
  }

  @Override
  public void thumbnailUpdated(UUID documentId, long snapshotVersion) {
    send(
        DOCUMENT_EVENTS,
        new DocumentEvent(
            "thumbnail.updated", documentId, Map.of("snapshotVersion", snapshotVersion)));
  }

  @Override
  public void collaborationChanged(UUID workspaceId, boolean enabled) {
    send(COLLABORATION_CHANGED, new CollaborationChanged(workspaceId, enabled));
  }

  private void send(String channel, Object message) {
    AfterCommit.run(() -> {
      try {
        redis.convertAndSend(channel, json.writeValueAsString(message));
      } catch (DataAccessException e) {
        LOG.error("Could not tell canvas sync on {}: {}", channel, e.toString());
      }
    });
  }
}
