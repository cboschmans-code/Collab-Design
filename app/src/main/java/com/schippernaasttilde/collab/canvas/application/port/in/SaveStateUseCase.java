package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** From an editor, when collaboration is off. */
@UseCase
public interface SaveStateUseCase {

  Either<CanvasFailure, StoredSnapshot> handle(SaveState command);

  /**
   * @param state not copied, because it can be 20 MB
   * @param projection JSON, null when it could not be built
   */
  record SaveState(
      UUID userId,
      UUID documentId,
      long baseVersion,
      byte[] state,
      byte[] projection,
      String yjsVersion) {

    public SaveState {
      if (!isState(state) || !Input.isText(yjsVersion)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, SaveState> validateThenCreate(
        UUID userId,
        UUID documentId,
        long baseVersion,
        byte[] state,
        byte[] projection,
        String yjsVersion) {
      return Validation.combine(
              isState(state)
                  ? Validation.<InvalidField, byte[]>valid(state)
                  : Validation.<InvalidField, byte[]>invalid(InvalidField.STATE),
              Input.text(yjsVersion, InvalidField.YJS_VERSION))
          .ap((validState, validYjs) ->
              new SaveState(userId, documentId, baseVersion, validState, projection, validYjs));
    }

    /** Even an empty document has a state of two bytes. */
    private static boolean isState(byte[] state) {
      return state != null && state.length > 0;
    }
  }
}
