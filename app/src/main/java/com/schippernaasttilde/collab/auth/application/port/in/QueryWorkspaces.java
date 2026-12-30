package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.application.view.DeletedWorkspaceView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryWorkspaces {

  List<WorkspaceView> listMine(UUID userId);

  /** What the user can restore, the last deleted first. */
  List<DeletedWorkspace> listDeleted(UUID userId);

  /**
   * Newest first.
   *
   * @param action null for every action
   * @param before the last entry of the previous page, null for the first page
   */
  Either<AuthFailure, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit);

  record DeletedWorkspace(DeletedWorkspaceView workspace, Instant restorableUntil) {}
}
