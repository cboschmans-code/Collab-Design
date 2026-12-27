package com.schippernaasttilde.collab.auth.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The table of workspaces. */
public interface WorkspaceRecords {

  Optional<WorkspaceRecord> findById(UUID id);

  /** Also by a deleted workspace. */
  boolean isSlugTaken(String slug);

  void save(WorkspaceRecord workspace);
}
