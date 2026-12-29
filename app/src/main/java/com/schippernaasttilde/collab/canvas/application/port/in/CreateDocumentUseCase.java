package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface CreateDocumentUseCase {

  Either<CanvasFailure, DocumentView> handle(CreateDocument command);

  record CreateDocument(UUID userId, UUID workspaceId, String title) {

    public CreateDocument {
      if (!Input.isText(title)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, CreateDocument> validateThenCreate(
        UUID userId, UUID workspaceId, String title) {
      return Input.text(title, InvalidField.TITLE)
          .map(validTitle -> new CreateDocument(userId, workspaceId, validTitle))
          .mapError(List::of);
    }
  }
}
