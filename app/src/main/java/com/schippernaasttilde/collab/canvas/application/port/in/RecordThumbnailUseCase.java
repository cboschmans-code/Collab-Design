package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.UUID;

/** From the worker. */
@UseCase
public interface RecordThumbnailUseCase {

  void handle(RecordThumbnail command);

  record RecordThumbnail(UUID documentId, long snapshotVersion, String objectKey) {

    public RecordThumbnail {
      if (!Input.isText(objectKey)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RecordThumbnail> validateThenCreate(
        UUID documentId, long snapshotVersion, String objectKey) {
      return Input.text(objectKey, InvalidField.OBJECT_KEY)
          .map(validObjectKey -> new RecordThumbnail(documentId, snapshotVersion, validObjectKey))
          .mapError(List::of);
    }
  }
}
