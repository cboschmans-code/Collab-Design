package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.QueryCanvasSettings;
import com.schippernaasttilde.collab.canvas.application.port.in.SetCollaborationUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.SetCollaborationUseCase.SetCollaboration;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.canvas.api.CanvasSettingsApi;
import com.schippernaasttilde.contracts.canvas.model.CanvasSettings;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class CanvasSettingsController implements CanvasSettingsApi {

  private final QueryCanvasSettings queries;
  private final SetCollaborationUseCase setCollaboration;

  CanvasSettingsController(QueryCanvasSettings queries, SetCollaborationUseCase setCollaboration) {
    this.queries = queries;
    this.setCollaboration = setCollaboration;
  }

  @Override
  public ResponseEntity<CanvasSettings> getCanvasSettings(UUID workspaceId) {
    return ResponseEntity.ok(
        new CanvasSettings(
            queries
                .isCollaborationEnabled(CurrentUser.get().id(), workspaceId)
                .getOrElseThrow(CanvasProblems::exception)));
  }

  @Override
  public ResponseEntity<Void> updateCanvasSettings(UUID workspaceId, CanvasSettings request) {
    setCollaboration
        .handle(
            new SetCollaboration(
                CurrentUser.get().id(), workspaceId, request.getCollaborationEnabled()))
        .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.noContent().build();
  }
}
