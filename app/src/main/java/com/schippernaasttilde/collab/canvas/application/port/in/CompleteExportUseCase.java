package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.UUID;

/** From the worker. Changes nothing when the export is finished or gone. */
@UseCase
public interface CompleteExportUseCase {

  void handle(CompleteExport command);

  record CompleteExport(UUID exportId, String objectKey) {

    public CompleteExport {
      if (!Input.isText(objectKey)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, CompleteExport> validateThenCreate(
        UUID exportId, String objectKey) {
      return Input.text(objectKey, InvalidField.OBJECT_KEY)
          .map(validObjectKey -> new CompleteExport(exportId, validObjectKey))
          .mapError(List::of);
    }
  }
}
