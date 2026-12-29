package com.schippernaasttilde.collab.canvas.adapter.in.internal;

import static com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems.valid;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems;
import com.schippernaasttilde.collab.canvas.adapter.in.web.StateResponses;
import com.schippernaasttilde.collab.canvas.adapter.in.web.Uploads;
import com.schippernaasttilde.collab.canvas.application.port.in.AdmitToSync;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryStates;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshotUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshotUseCase.StoreSnapshot;
import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.contracts.canvasinternal.api.CanvasInternalApi;
import com.schippernaasttilde.contracts.canvasinternal.model.AccessBatchRequest;
import com.schippernaasttilde.contracts.canvasinternal.model.AccessDecision;
import com.schippernaasttilde.contracts.canvasinternal.model.AccessLevel;
import com.schippernaasttilde.contracts.canvasinternal.model.AccessRequest;
import com.schippernaasttilde.contracts.canvasinternal.model.SnapshotMeta;
import com.schippernaasttilde.contracts.canvasinternal.model.StoredSnapshot;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** What canvas sync calls. The security configuration only lets service tokens through. */
@RestController
@Profile("app")
class CanvasSyncController implements CanvasInternalApi {

  private final AdmitToSync admissions;
  private final ResolveAccess access;
  private final QueryStates states;
  private final StoreSnapshotUseCase storeSnapshot;

  CanvasSyncController(
      AdmitToSync admissions,
      ResolveAccess access,
      QueryStates states,
      StoreSnapshotUseCase storeSnapshot) {
    this.admissions = admissions;
    this.access = access;
    this.states = states;
    this.storeSnapshot = storeSnapshot;
  }

  @Override
  public ResponseEntity<AccessDecision> resolveAccess(UUID id, AccessRequest request) {
    var it = admissions.admit(request.getUserId(), id);
    return ResponseEntity.ok(
        new AccessDecision(level(it.access()), it.collaborationEnabled(), it.deleted())
            .workspaceId(it.workspaceId()));
  }

  @Override
  public ResponseEntity<Map<String, AccessLevel>> resolveAccessOfUsers(AccessBatchRequest request) {
    var answers = new HashMap<String, AccessLevel>();
    access
        .accessOf(request.getUserIds(), request.getDocumentId())
        .forEach((user, level) -> answers.put(user.toString(), level(level)));
    return ResponseEntity.ok(answers);
  }

  private static AccessLevel level(DocumentAccessLevel level) {
    return AccessLevel.valueOf(level.name());
  }

  @Override
  public ResponseEntity<Resource> loadState(UUID id) {
    var state = states.latest(id).getOrElseThrow(CanvasProblems::exception);
    return StateResponses.headers(state)
        .header("X-Workspace-Id", state.workspaceId().toString())
        .body(StateResponses.body(state));
  }

  @Override
  public ResponseEntity<StoredSnapshot> storeSnapshot(
      UUID id, MultipartFile state, SnapshotMeta meta, MultipartFile projection) {
    var stored =
        valid(
                StoreSnapshot.validateThenCreate(
                    id,
                    meta.getBaseVersion(),
                    Uploads.bytes(state),
                    Uploads.bytes(projection),
                    meta.getEditorIds(),
                    meta.getYjsVersion(),
                    meta.getStreamId()))
            .flatMap(storeSnapshot::handle)
            .getOrElseThrow(CanvasProblems::exception);
    if (stored.overSoftLimit()) {
      throw overSoftLimit(stored.version());
    }
    return ResponseEntity.status(HttpStatus.CREATED).body(new StoredSnapshot(stored.version()));
  }

  /** Stored all the same: canvas sync needs the version to go on, and raises an alert. */
  private static ErrorResponseException overSoftLimit(long version) {
    var problem = Problems.of(HttpStatus.CONTENT_TOO_LARGE, "STATE_OVER_SOFT_LIMIT");
    problem.setProperty("snapshotVersion", version);
    return new ErrorResponseException(HttpStatus.CONTENT_TOO_LARGE, problem, null);
  }
}
