package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * A document for one user.
 *
 * @param canManage whether they may delete it
 */
public record DocumentView(
    UUID id,
    UUID workspaceId,
    String title,
    UUID ownerId,
    boolean canEdit,
    boolean canShare,
    boolean canManage,
    boolean collaborationEnabled,
    long snapshotVersion,
    long sizeBytes,
    Instant lastEditedAt) {}
