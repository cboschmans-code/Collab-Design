package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.UUID;

/** A comment as stored. */
public record CommentRecord(
    UUID id, UUID authorId, String body, Instant createdAt, Instant editedAt, Instant deletedAt) {}
