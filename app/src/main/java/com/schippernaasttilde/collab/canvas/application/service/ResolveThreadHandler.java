package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveThreadUseCase;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class ResolveThreadHandler implements ResolveThreadUseCase {

  private final CommentChanges comments;
  private final Clock clock;

  public ResolveThreadHandler(CommentChanges comments, Clock clock) {
    this.comments = comments;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(ResolveThread command) {
    return comments
        .apply(
            command.userId(),
            command.threadId(),
            it ->
                it.thread()
                    .setResolved(
                        command.resolved(),
                        it.access().user(),
                        it.access().level(),
                        clock.instant()))
        .mapLeft(CanvasFailures::of);
  }
}
