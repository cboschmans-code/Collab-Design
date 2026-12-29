package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** From canvas sync. Repeating it with the same stream id changes nothing. */
@UseCase
public interface StoreSnapshotUseCase {

  Either<CanvasFailure, StoredSnapshot> handle(StoreSnapshot command);

  /**
   * @param state not copied, because it can be 20 MB
   * @param projection JSON, null when it could not be built
   */
  record StoreSnapshot(
      UUID documentId,
      long baseVersion,
      byte[] state,
      byte[] projection,
      Set<UUID> editorIds,
      String yjsVersion,
      String streamId) {

    public StoreSnapshot {
      if (!isState(state)
          || !Input.areIds(editorIds)
          || !Input.isText(yjsVersion)
          || !Input.isText(streamId)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, StoreSnapshot> validateThenCreate(
        UUID documentId,
        long baseVersion,
        byte[] state,
        byte[] projection,
        Collection<UUID> editorIds,
        String yjsVersion,
        String streamId) {
      return Validation.combine(
              isState(state)
                  ? Validation.<InvalidField, byte[]>valid(state)
                  : Validation.<InvalidField, byte[]>invalid(InvalidField.STATE),
              Input.ids(editorIds, InvalidField.EDITOR_IDS),
              Input.text(yjsVersion, InvalidField.YJS_VERSION),
              Input.text(streamId, InvalidField.STREAM_ID))
          .ap((validState, validEditors, validYjs, validStream) ->
              new StoreSnapshot(
                  documentId,
                  baseVersion,
                  validState,
                  projection,
                  validEditors,
                  validYjs,
                  validStream));
    }

    /** Even an empty document has a state of two bytes. */
    private static boolean isState(byte[] state) {
      return state != null && state.length > 0;
    }
  }
}
