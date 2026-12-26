package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.UUID;

public record DocumentSummaryView(
    UUID id, String title, UUID ownerId, Instant lastEditedAt, boolean hasThumbnail) {}
