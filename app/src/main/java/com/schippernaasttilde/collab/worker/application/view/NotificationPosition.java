package com.schippernaasttilde.collab.worker.application.view;

import java.time.Instant;
import java.util.UUID;

/** The last notification of a page: the next page starts after it. */
public record NotificationPosition(Instant createdAt, UUID id) {}
