package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A thread as stored.
 *
 * @param nodeId null for a point on the page
 * @param resolvedAt null for an open thread, like resolvedBy
 * @param comments also the deleted ones, oldest first
 */
public record CommentThreadRecord(
    UUID id,
    UUID workspaceId,
    UUID documentId,
    String pageId,
    String nodeId,
    double x,
    double y,
    UUID startedBy,
    Instant createdAt,
    Instant resolvedAt,
    UUID resolvedBy,
    List<CommentRecord> comments) {}
