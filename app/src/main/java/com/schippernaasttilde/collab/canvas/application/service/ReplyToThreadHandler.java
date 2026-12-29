package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplyToThreadUseCase;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class ReplyToThreadHandler implements ReplyToThreadUseCase {

  private final CommentChanges comments;
  private final IdGenerator ids;
  private final Clock clock;

  public ReplyToThreadHandler(CommentChanges comments, IdGenerator ids, Clock clock) {
    this.comments = comments;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, CommentThreadView.CommentView> handle(ReplyToThread command) {
    return comments
        .find(command.userId(), command.threadId())
        .flatMap(it ->
            CommentBody.validateThenCreate(command.body())
                .toEither()
                .<CanvasError>mapLeft(error -> error)
                .flatMap(body ->
                    it.thread()
                        .reply(
                            new CommentId(ids.next()), it.access().user(), body, clock.instant()))
                .map(comment -> {
                  comments.save(it.thread());
                  comments.announce(it.access().document(), it.thread(), comment);
                  return CommentViews.view(comment);
                }))
        .mapLeft(CanvasFailures::of);
  }
}
