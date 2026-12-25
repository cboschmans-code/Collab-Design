package com.schippernaasttilde.collab.auth.application.view;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEntryView(
    UUID id,
    String action,
    UUID actorId,
    UUID targetId,
    Map<String, String> details,
    Instant createdAt) {}
