package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshots;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshots.SingleUserState;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.canvas.api.StatesApi;
import com.schippernaasttilde.contracts.canvas.model.SavedState;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** For the editor when collaboration is off, and for previews. */
@RestController
@Profile("app")
class StatesController implements StatesApi {

  private final StoreSnapshots snapshots;

  StatesController(StoreSnapshots snapshots) {
    this.snapshots = snapshots;
  }

  @Override
  public ResponseEntity<Resource> getState(UUID id) {
    return StateResponses.of(
        snapshots
            .latestState(CurrentUser.get().id(), id)
            .getOrElseThrow(CanvasProblems::exception));
  }

  @Override
  public ResponseEntity<SavedState> saveState(
      UUID id, MultipartFile state, Long baseVersion, String yjsVersion, MultipartFile projection) {
    var saved =
        snapshots
            .saveSingleUser(
                new SingleUserState(
                    CurrentUser.get().id(),
                    id,
                    baseVersion,
                    Uploads.bytes(state),
                    Uploads.bytes(projection),
                    yjsVersion))
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.ok(new SavedState(saved.version(), saved.overSoftLimit()));
  }
}
