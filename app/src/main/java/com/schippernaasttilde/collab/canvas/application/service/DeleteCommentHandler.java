package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteCommentUseCase;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class DeleteCommentHandler implements DeleteCommentUseCase {

  private final CommentChanges comments;
  private final Clock clock;

  public DeleteCommentHandler(CommentChanges comments, Clock clock) {
    this.comments = comments;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(DeleteComment command) {
    return comments
        .apply(
            command.userId(),
            command.threadId(),
            it ->
                it.thread()
                    .delete(
                        new CommentId(command.commentId()), it.access().user(), clock.instant()))
        .mapLeft(CanvasFailures::of);
  }
}
