package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.application.view.DeletedWorkspaceView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ManageWorkspaces {

  /** The creator becomes its owner. */
  Either<AuthError, WorkspaceView> create(UUID actorId, String name, String slug);

  Either<AuthError, Void> rename(UUID actorId, UUID workspaceId, String name);

  Either<AuthError, Void> delete(UUID actorId, UUID workspaceId);

  /** Not found for who is not an owner, and when it was deleted too long ago. */
  Either<AuthError, Void> restore(UUID actorId, UUID workspaceId);

  /** What the user can restore, the last deleted first. */
  List<DeletedWorkspace> listDeleted(UUID userId);

  record DeletedWorkspace(DeletedWorkspaceView workspace, Instant restorableUntil) {}

  /**
   * @param reason only used to set it
   */
  Either<AuthError, Void> setLegalHold(
      UUID actorId, UUID workspaceId, boolean enabled, String reason);

  List<WorkspaceView> listMine(UUID userId);

  /**
   * Newest first.
   *
   * @param action null for every action
   * @param before the last entry of the previous page, null for the first page
   */
  Either<AuthError, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit);
}
