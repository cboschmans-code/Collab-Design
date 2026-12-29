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
public interface EditCommentUseCase {

  Either<CanvasFailure, Void> handle(EditComment command);

  record EditComment(UUID userId, UUID threadId, UUID commentId, String body) {

    public EditComment {
      if (!Input.isText(body)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, EditComment> validateThenCreate(
        UUID userId, UUID threadId, UUID commentId, String body) {
      return Input.text(body, InvalidField.COMMENT)
          .map(validBody -> new EditComment(userId, threadId, commentId, validBody))
          .mapError(List::of);
    }
  }
}
