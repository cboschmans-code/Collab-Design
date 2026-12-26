package com.schippernaasttilde.collab.canvas.adapter.out.redis;

import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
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
  public void accessChanged(DocumentId documentId, Set<UserId> users) {
    var ids = users.stream().map(UserId::value).toList();
    send(PERMISSIONS_CHANGED, new PermissionsChanged(documentId.value(), ids));
  }

  @Override
  public void accessChangedForEveryone(DocumentId documentId) {
    send(PERMISSIONS_CHANGED, new PermissionsChanged(documentId.value(), null));
  }

  @Override
  public void renamed(DocumentId documentId, String title) {
    send(
        DOCUMENT_EVENTS,
        new DocumentEvent("document.renamed", documentId.value(), Map.of("title", title)));
  }

  @Override
  public void deleted(DocumentId documentId) {
    send(DOCUMENT_EVENTS, new DocumentEvent("document.deleted", documentId.value(), Map.of()));
  }

  @Override
  public void commentChanged(DocumentId documentId, CommentId threadId) {
    send(
        DOCUMENT_EVENTS,
        new DocumentEvent(
            "comment.changed", documentId.value(), Map.of("threadId", threadId.value())));
  }

  @Override
  public void thumbnailUpdated(DocumentId documentId, long snapshotVersion) {
    send(
        DOCUMENT_EVENTS,
        new DocumentEvent(
            "thumbnail.updated", documentId.value(), Map.of("snapshotVersion", snapshotVersion)));
  }

  @Override
  public void collaborationChanged(WorkspaceId workspaceId, boolean enabled) {
    send(COLLABORATION_CHANGED, new CollaborationChanged(workspaceId.value(), enabled));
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
