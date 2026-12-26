package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * @param name null for the workspace, for a DM, and for a channel that the viewer cannot read
 */
public record GrantView(SubjectType type, UUID subjectId, String name, Role role, Instant at) {

  public enum SubjectType {
    USER,
    CHANNEL,
    WORKSPACE
  }

  public enum Role {
    EDITOR,
    VIEWER
  }
}
