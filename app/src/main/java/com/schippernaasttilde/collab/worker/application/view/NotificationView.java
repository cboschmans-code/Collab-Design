package com.schippernaasttilde.collab.worker.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * @param kind MENTION, DM, THREAD_REPLY or DOC_SHARED
 * @param readAt null when unread
 */
public record NotificationView(
    UUID id,
    UUID workspaceId,
    String kind,
    String title,
    String body,
    String link,
    Instant readAt,
    Instant createdAt) {}
