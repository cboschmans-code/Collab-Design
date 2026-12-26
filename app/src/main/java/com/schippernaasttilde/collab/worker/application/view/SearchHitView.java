package com.schippernaasttilde.collab.worker.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * @param kind MESSAGE, DOCUMENT or FILE
 * @param snippet null when it has no text
 */
public record SearchHitView(
    String kind,
    UUID id,
    UUID containerId,
    String title,
    String snippet,
    UUID authorId,
    Instant createdAt) {}
