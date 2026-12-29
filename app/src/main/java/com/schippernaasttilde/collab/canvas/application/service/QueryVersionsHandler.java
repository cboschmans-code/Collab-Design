package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryVersions;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class QueryVersionsHandler implements QueryVersions {

  private final DocumentQueries queries;
  private final DocumentGate gate;

  public QueryVersionsHandler(DocumentQueries queries, DocumentGate gate) {
    this.queries = queries;
    this.gate = gate;
  }

  @Override
  public Either<CanvasFailure, List<VersionView>> versions(
      UUID userId, UUID documentId, Long before, int limit) {
    return gate.viewable(userId, documentId)
        .map(it -> queries.versions(documentId, before, limit))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  public Either<CanvasFailure, StateView> state(UUID userId, UUID documentId, long version) {
    return gate.viewable(userId, documentId)
        .flatMap(it ->
            queries
                .state(documentId, version)
                .<Either<CanvasError, StateView>>map(Either::right)
                .orElseGet(() -> Either.left(new VersionNotFound(version))))
        .mapLeft(CanvasFailures::of);
  }
}
