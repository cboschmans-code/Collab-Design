package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import java.time.Instant;
import java.util.UUID;

/**
 * An export as stored.
 *
 * @param pageId null for the first one
 * @param objectKey null until there is a file
 */
public record ExportRecord(
    UUID id,
    UUID workspaceId,
    UUID documentId,
    long snapshotVersion,
    ExportView.Format format,
    String pageId,
    UUID requestedBy,
    Instant createdAt,
    ExportView.Status status,
    String objectKey,
    String error) {}
