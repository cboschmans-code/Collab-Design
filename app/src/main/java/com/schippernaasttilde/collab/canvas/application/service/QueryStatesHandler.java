package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryStates;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import io.vavr.control.Either;
import java.io.InputStream;
import java.util.UUID;

public class QueryStatesHandler implements QueryStates {

  private final DocumentRepository documents;
  private final DocumentQueries queries;
  private final DocumentGate gate;

  public QueryStatesHandler(
      DocumentRepository documents, DocumentQueries queries, DocumentGate gate) {
    this.documents = documents;
    this.queries = queries;
    this.gate = gate;
  }

  @Override
  public Either<CanvasFailure, StateView> latest(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .flatMap(it -> stateOf(it.document()))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  public Either<CanvasFailure, StateView> latest(UUID documentId) {
    return documents
        .findById(new DocumentId(documentId))
        .filter(it -> !it.isDeleted())
        .map(this::stateOf)
        .orElseGet(() -> Either.left(new DocumentNotFound(new DocumentId(documentId))))
        .mapLeft(CanvasFailures::of);
  }

  private Either<CanvasError, StateView> stateOf(CanvasDocument document) {
    if (document.snapshotVersion() == 0) {
      return Either.right(
          new StateView(document.workspaceId().value(), 0, 0, InputStream.nullInputStream()));
    }
    return queries
        .state(document.id().value(), document.snapshotVersion())
        .<Either<CanvasError, StateView>>map(Either::right)
        .orElseGet(() -> Either.left(new VersionNotFound(document.snapshotVersion())));
  }
}
