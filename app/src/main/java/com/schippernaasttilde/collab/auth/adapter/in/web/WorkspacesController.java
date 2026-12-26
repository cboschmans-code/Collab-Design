package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.ManageWorkspaces;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.auth.api.WorkspacesApi;
import com.schippernaasttilde.contracts.auth.model.AuditEntry;
import com.schippernaasttilde.contracts.auth.model.AuditEntryList;
import com.schippernaasttilde.contracts.auth.model.DeletedWorkspace;
import com.schippernaasttilde.contracts.auth.model.DeletedWorkspaceList;
import com.schippernaasttilde.contracts.auth.model.NewWorkspace;
import com.schippernaasttilde.contracts.auth.model.WorkspaceChange;
import com.schippernaasttilde.contracts.auth.model.WorkspaceList;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class WorkspacesController implements WorkspacesApi {

  private final ManageWorkspaces workspaces;

  WorkspacesController(ManageWorkspaces workspaces) {
    this.workspaces = workspaces;
  }

  @Override
  public ResponseEntity<WorkspaceList> listWorkspaces() {
    return ResponseEntity.ok(
        new WorkspaceList(
            workspaces.listMine(CurrentUser.get().id()).stream()
                .map(ApiModels::workspace)
                .toList()));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.auth.model.Workspace> createWorkspace(
      NewWorkspace request) {
    var created =
        workspaces
            .create(CurrentUser.get().id(), request.getName(), request.getSlug())
            .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(ApiModels.workspace(created));
  }

  @Override
  public ResponseEntity<Void> renameWorkspace(UUID id, WorkspaceChange change) {
    workspaces
        .rename(CurrentUser.get().id(), id, change.getName())
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> deleteWorkspace(UUID id) {
    workspaces.delete(CurrentUser.get().id(), id).getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> restoreWorkspace(UUID id) {
    workspaces.restore(CurrentUser.get().id(), id).getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<DeletedWorkspaceList> listDeletedWorkspaces() {
    return ResponseEntity.ok(
        new DeletedWorkspaceList(
            workspaces.listDeleted(CurrentUser.get().id()).stream()
                .map(WorkspacesController::deleted)
                .toList()));
  }

  private static DeletedWorkspace deleted(ManageWorkspaces.DeletedWorkspace it) {
    var workspace = it.workspace();
    return new DeletedWorkspace(
            workspace.id(),
            workspace.name(),
            workspace.slug(),
            workspace.deletedAt(),
            it.restorableUntil())
        .deletedBy(workspace.deletedBy());
  }

  @Override
  public ResponseEntity<Void> setLegalHold(
      UUID id, com.schippernaasttilde.contracts.auth.model.LegalHold hold) {
    workspaces
        .setLegalHold(CurrentUser.get().id(), id, hold.getEnabled(), hold.getReason())
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<AuditEntryList> listAuditEntries(
      UUID id, String action, String cursor, Integer limit) {
    var rows =
        workspaces
            .listAuditEntries(
                CurrentUser.get().id(), id, action, ApiModels.cursor(cursor), limit + 1)
            .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.ok(
        new AuditEntryList(ApiModels.page(rows, limit, WorkspacesController::entry))
            .nextCursor(ApiModels.nextCursor(rows, limit, AuditEntryView::id)));
  }

  private static AuditEntry entry(AuditEntryView it) {
    return new AuditEntry(it.id(), it.action(), it.details(), it.createdAt())
        .actorId(it.actorId())
        .targetId(it.targetId());
  }
}
