package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryDocuments;
import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.view.DocumentSummaryView;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.WorkspaceNotFound;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class QueryDocumentsHandler implements QueryDocuments {

  private final DocumentGate gate;
  private final DocumentViews views;
  private final DocumentQueries queries;
  private final Workspaces workspaces;
  private final ChannelMembership channels;

  public QueryDocumentsHandler(
      DocumentGate gate,
      DocumentViews views,
      DocumentQueries queries,
      Workspaces workspaces,
      ChannelMembership channels) {
    this.gate = gate;
    this.views = views;
    this.queries = queries;
    this.workspaces = workspaces;
    this.channels = channels;
  }

  @Override
  public Either<CanvasFailure, DocumentView> document(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId).map(views::of).mapLeft(CanvasFailures::of);
  }

  @Override
  public Either<CanvasFailure, List<DocumentSummaryView>> documents(DocumentFilter it) {
    return Readers.find(workspaces, channels, it.userId(), it.workspaceId())
        .<Either<CanvasError, DocumentQueries.Reader>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()))
        .map(reader ->
            queries.readable(
                reader,
                new DocumentQueries.Filter(
                    it.title(),
                    it.owned(),
                    it.after() == null ? null : it.after().lastEditedAt(),
                    it.after() == null ? null : it.after().id(),
                    it.limit())))
        .mapLeft(CanvasFailures::of);
  }
}
