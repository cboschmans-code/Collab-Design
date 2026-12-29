package com.schippernaasttilde.collab.canvas.adapter.in.web;

import static com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems.valid;

import com.schippernaasttilde.collab.canvas.application.port.in.NameVersionUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.NameVersionUseCase.NameVersion;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryVersions;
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

  private final QueryVersions queries;
  private final NameVersionUseCase nameVersion;

  VersionsController(QueryVersions queries, NameVersionUseCase nameVersion) {
    this.queries = queries;
    this.nameVersion = nameVersion;
  }

  @Override
  public ResponseEntity<VersionPage> listVersions(UUID id, String cursor, Integer limit) {
    var before =
        cursor == null ? null : Cursors.decode(cursor, 1, it -> Long.valueOf(it.getFirst()));
    var found =
        queries
            .versions(CurrentUser.get().id(), id, before, limit)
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
        valid(NameVersion.validateThenCreate(CurrentUser.get().id(), id, request.getName()))
            .flatMap(nameVersion::handle)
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
        queries
            .state(CurrentUser.get().id(), id, version)
            .getOrElseThrow(CanvasProblems::exception));
  }
}
