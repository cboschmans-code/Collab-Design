package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.DocumentSummaryView;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryDocuments {

  Either<CanvasFailure, DocumentView> document(UUID userId, UUID documentId);

  /** Those that the user can open, last edited first. */
  Either<CanvasFailure, List<DocumentSummaryView>> documents(DocumentFilter filter);

  /**
   * @param title part of it, or null
   * @param after the last one of the page before, or null
   */
  record DocumentFilter(
      UUID userId, UUID workspaceId, String title, boolean owned, Position after, int limit) {}

  record Position(Instant lastEditedAt, UUID id) {}
}
