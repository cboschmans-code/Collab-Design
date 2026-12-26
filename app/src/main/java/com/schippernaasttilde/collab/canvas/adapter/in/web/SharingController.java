package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.ShareDocuments;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.canvas.api.SharingApi;
import com.schippernaasttilde.contracts.canvas.model.Grant;
import com.schippernaasttilde.contracts.canvas.model.GrantList;
import com.schippernaasttilde.contracts.canvas.model.GrantRole;
import com.schippernaasttilde.contracts.canvas.model.GrantSubjectType;
import com.schippernaasttilde.contracts.canvas.model.NewGrants;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class SharingController implements SharingApi {

  private final ShareDocuments sharing;

  SharingController(ShareDocuments sharing) {
    this.sharing = sharing;
  }

  @Override
  public ResponseEntity<GrantList> listGrants(UUID id) {
    return ResponseEntity.ok(
        new GrantList(
            sharing
                .listGrants(CurrentUser.get().id(), id)
                .getOrElseThrow(CanvasProblems::exception)
                .stream()
                .map(SharingController::grant)
                .toList()));
  }

  private static Grant grant(GrantView it) {
    return new Grant(
            GrantSubjectType.valueOf(it.type().name()),
            it.subjectId(),
            GrantRole.valueOf(it.role().name()),
            it.at())
        .name(it.name());
  }

  @Override
  public ResponseEntity<Void> replaceGrants(UUID id, NewGrants request) {
    var grants =
        request.getItems().stream()
            .map(it ->
                new ShareDocuments.NewGrant(
                    GrantView.SubjectType.valueOf(it.getSubjectType().name()),
                    it.getSubjectId(),
                    GrantView.Role.valueOf(it.getRole().name())))
            .toList();
    sharing
        .replaceGrants(CurrentUser.get().id(), id, grants)
        .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.noContent().build();
  }
}
