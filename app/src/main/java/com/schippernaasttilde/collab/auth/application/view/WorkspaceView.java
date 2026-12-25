package com.schippernaasttilde.collab.auth.application.view;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.util.UUID;

public record WorkspaceView(
    UUID id, String name, String slug, WorkspaceRole role, boolean legalHold) {}
