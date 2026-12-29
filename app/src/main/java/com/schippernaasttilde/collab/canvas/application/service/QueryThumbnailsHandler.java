package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryThumbnails;
import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.ThumbnailNotFound;
import io.vavr.control.Either;
import java.util.UUID;

public class QueryThumbnailsHandler implements QueryThumbnails {

  private final DocumentGate gate;
  private final ObjectStore store;

  public QueryThumbnailsHandler(DocumentGate gate, ObjectStore store) {
    this.gate = gate;
    this.store = store;
  }

  @Override
  public Either<CanvasFailure, SignedLink> thumbnail(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .flatMap(it ->
            it.document()
                .thumbnailKey()
                .<Either<CanvasError, SignedLink>>map(key -> Either.right(store.thumbnail(key)))
                .orElseGet(() -> Either.left(new ThumbnailNotFound(it.document().id()))))
        .mapLeft(CanvasFailures::of);
  }
}
