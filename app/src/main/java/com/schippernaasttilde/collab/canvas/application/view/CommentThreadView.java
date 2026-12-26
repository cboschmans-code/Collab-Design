package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param nodeId null for a point on the page
 * @param resolvedAt null for an open thread, like resolvedBy
 */
public record CommentThreadView(
    UUID id,
    String pageId,
    String nodeId,
    double x,
    double y,
    UUID startedBy,
    Instant createdAt,
    Instant resolvedAt,
    UUID resolvedBy,
    List<CommentView> comments) {

  /**
   * @param editedAt null when it was never edited
   */
  public record CommentView(
      UUID id, UUID authorId, String body, Instant createdAt, Instant editedAt) {}
}
