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
public interface ManageWorkspaces {

  /** The creator becomes its owner. */
  Either<AuthFailure, WorkspaceView> create(UUID actorId, String name, String slug);

  Either<AuthFailure, Void> rename(UUID actorId, UUID workspaceId, String name);

  Either<AuthFailure, Void> delete(UUID actorId, UUID workspaceId);

  /** Not found for who is not an owner, and when it was deleted too long ago. */
  Either<AuthFailure, Void> restore(UUID actorId, UUID workspaceId);

  /** What the user can restore, the last deleted first. */
  List<DeletedWorkspace> listDeleted(UUID userId);

  record DeletedWorkspace(DeletedWorkspaceView workspace, Instant restorableUntil) {}

  /**
   * @param reason only used to set it
   */
  Either<AuthFailure, Void> setLegalHold(
      UUID actorId, UUID workspaceId, boolean enabled, String reason);

  List<WorkspaceView> listMine(UUID userId);

  /**
   * Newest first.
   *
   * @param action null for every action
   * @param before the last entry of the previous page, null for the first page
   */
  Either<AuthFailure, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit);
}
