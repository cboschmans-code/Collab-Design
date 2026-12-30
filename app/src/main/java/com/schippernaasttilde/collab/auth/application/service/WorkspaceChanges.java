package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import io.vavr.control.Either;

/** Saves a workspace, and tells what happened to it. */
public class WorkspaceChanges {

  private final WorkspaceRepository workspaces;
  private final WorkspaceEventRecorder recorder;

  public WorkspaceChanges(WorkspaceRepository workspaces, WorkspaceEventRecorder recorder) {
    this.workspaces = workspaces;
    this.recorder = recorder;
  }

  Either<AuthError, Void> save(Workspace workspace) {
    workspaces.save(workspace);
    recorder.record(workspace.drainEvents());
    return Either.right(null);
  }
}
