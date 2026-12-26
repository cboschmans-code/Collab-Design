package com.schippernaasttilde.collab.auth.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * @param deletedBy the name of who did it
 */
public record DeletedWorkspaceView(
    UUID id, String name, String slug, Instant deletedAt, String deletedBy) {}
