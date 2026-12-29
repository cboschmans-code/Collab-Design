package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryComments;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentQueries;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class QueryCommentsHandler implements QueryComments {

  private final CommentQueries queries;
  private final DocumentGate gate;

  public QueryCommentsHandler(CommentQueries queries, DocumentGate gate) {
    this.queries = queries;
    this.gate = gate;
  }

  @Override
  public Either<CanvasFailure, List<CommentThreadView>> threads(
      UUID userId, UUID documentId, Boolean resolved, UUID after, int limit) {
    return gate.viewable(userId, documentId)
        .map(it -> queries.threads(documentId, resolved, after, limit))
        .mapLeft(CanvasFailures::of);
  }
}
