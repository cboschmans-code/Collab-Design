package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.StartThreadUseCase;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.factory.CommentThreadFactory;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import io.vavr.control.Validation;

public class StartThreadHandler implements StartThreadUseCase {

  private final DocumentGate gate;
  private final CommentChanges comments;
  private final CommentThreadFactory factory;

  public StartThreadHandler(
      DocumentGate gate, CommentChanges comments, CommentThreadFactory factory) {
    this.gate = gate;
    this.comments = comments;
    this.factory = factory;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, CommentThreadView> handle(StartThread command) {
    return gate.viewable(command.userId(), command.documentId())
        .flatMap(access ->
            Validation.combine(
                    PageId.validateThenCreate(command.pageId()),
                    CommentAnchor.validateThenCreate(command.nodeId(), command.x(), command.y()),
                    CommentBody.validateThenCreate(command.body()))
                .ap((page, anchor, body) ->
                    factory.start(access.document(), page, anchor, access.user(), body))
                .toEither()
                .<CanvasError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
                .map(thread -> {
                  comments.save(thread);
                  comments.announce(access.document(), thread, thread.comments().getFirst());
                  return CommentViews.view(thread);
                }))
        .mapLeft(CanvasFailures::of);
  }
}
