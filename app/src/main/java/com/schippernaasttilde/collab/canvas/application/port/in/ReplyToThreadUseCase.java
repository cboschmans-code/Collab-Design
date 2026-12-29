package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface ReplyToThreadUseCase {

  Either<CanvasFailure, CommentThreadView.CommentView> handle(ReplyToThread command);

  record ReplyToThread(UUID userId, UUID threadId, String body) {

    public ReplyToThread {
      if (!Input.isText(body)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, ReplyToThread> validateThenCreate(
        UUID userId, UUID threadId, String body) {
      return Input.text(body, InvalidField.COMMENT)
          .map(validBody -> new ReplyToThread(userId, threadId, validBody))
          .mapError(List::of);
    }
  }
}
