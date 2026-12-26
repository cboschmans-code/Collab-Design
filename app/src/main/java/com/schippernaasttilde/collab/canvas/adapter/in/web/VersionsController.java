package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.ManageVersions;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.contracts.canvas.api.VersionsApi;
import com.schippernaasttilde.contracts.canvas.model.NewVersionName;
import com.schippernaasttilde.contracts.canvas.model.Version;
import com.schippernaasttilde.contracts.canvas.model.VersionKind;
import com.schippernaasttilde.contracts.canvas.model.VersionPage;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class VersionsController implements VersionsApi {

  private final ManageVersions versions;

  VersionsController(ManageVersions versions) {
    this.versions = versions;
  }

  @Override
  public ResponseEntity<VersionPage> listVersions(UUID id, String cursor, Integer limit) {
    var before =
        cursor == null ? null : Cursors.decode(cursor, 1, it -> Long.valueOf(it.getFirst()));
    var found =
        versions
            .list(CurrentUser.get().id(), id, before, limit)
            .getOrElseThrow(CanvasProblems::exception);
    var page = new VersionPage(found.stream().map(VersionsController::version).toList());
    if (found.size() == limit) {
      page.nextCursor(Cursors.encode(String.valueOf(found.getLast().version())));
    }
    return ResponseEntity.ok(page);
  }

  @Override
  public ResponseEntity<Version> nameVersion(UUID id, NewVersionName request) {
    var named =
        versions
            .name(CurrentUser.get().id(), id, request.getName())
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(version(named));
  }

  private static Version version(VersionView it) {
    return new Version(
            it.version(),
            it.name() == null ? VersionKind.AUTO : VersionKind.NAMED,
            it.editorIds(),
            it.sizeBytes(),
            it.createdAt())
        .name(it.name())
        .namedBy(it.namedBy());
  }

  @Override
  public ResponseEntity<Resource> getVersionState(UUID id, Long version) {
    return StateResponses.of(
        versions
            .state(CurrentUser.get().id(), id, version)
            .getOrElseThrow(CanvasProblems::exception));
  }
}
