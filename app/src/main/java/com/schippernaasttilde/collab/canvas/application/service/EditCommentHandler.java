package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.EditCommentUseCase;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class EditCommentHandler implements EditCommentUseCase {

  private final CommentChanges comments;
  private final Clock clock;

  public EditCommentHandler(CommentChanges comments, Clock clock) {
    this.comments = comments;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(EditComment command) {
    return comments
        .apply(
            command.userId(),
            command.threadId(),
            it ->
                CommentBody.validateThenCreate(command.body())
                    .toEither()
                    .<CanvasError>mapLeft(error -> error)
                    .flatMap(body ->
                        it.thread()
                            .edit(
                                new CommentId(command.commentId()),
                                it.access().user(),
                                body,
                                clock.instant())))
        .mapLeft(CanvasFailures::of);
  }
}
