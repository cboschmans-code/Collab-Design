package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface RenameDocumentUseCase {

  Either<CanvasFailure, Void> handle(RenameDocument command);

  record RenameDocument(UUID userId, UUID documentId, String title) {

    public RenameDocument {
      if (!Input.isText(title)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RenameDocument> validateThenCreate(
        UUID userId, UUID documentId, String title) {
      return Input.text(title, InvalidField.TITLE)
          .map(validTitle -> new RenameDocument(userId, documentId, validTitle))
          .mapError(List::of);
    }
  }
}
