package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public interface StoreSnapshots {

  Either<CanvasError, StateView> latestState(UUID userId, UUID documentId);

  /** For canvas sync, which checks access itself. */
  Either<CanvasError, StateView> latestState(UUID documentId);

  /** From canvas sync. Repeating it with the same stream id changes nothing. */
  Either<CanvasError, StoredSnapshot> store(SyncedState state);

  /** From an editor, when collaboration is off. */
  Either<CanvasError, StoredSnapshot> saveSingleUser(SingleUserState state);

  /**
   * @param projection JSON, null when it could not be built
   */
  record SyncedState(
      UUID documentId,
      long baseVersion,
      byte[] state,
      byte[] projection,
      List<UUID> editorIds,
      String yjsVersion,
      String streamId) {}

  record SingleUserState(
      UUID userId,
      UUID documentId,
      long baseVersion,
      byte[] state,
      byte[] projection,
      String yjsVersion) {}
}
