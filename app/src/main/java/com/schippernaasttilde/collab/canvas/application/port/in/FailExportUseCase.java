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
public interface FailExportUseCase {

  void handle(FailExport command);

  record FailExport(UUID exportId, String reason) {

    public FailExport {
      if (!Input.isText(reason)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, FailExport> validateThenCreate(
        UUID exportId, String reason) {
      return Input.text(reason, InvalidField.REASON)
          .map(validReason -> new FailExport(exportId, validReason))
          .mapError(List::of);
    }
  }
}
