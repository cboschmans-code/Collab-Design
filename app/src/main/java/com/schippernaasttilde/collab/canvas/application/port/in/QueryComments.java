package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryComments {

  /**
   * @param resolved only those, or only the open ones; null for all
   * @param after the last one of the page before, or null
   */
  Either<CanvasFailure, List<CommentThreadView>> threads(
      UUID userId, UUID documentId, Boolean resolved, UUID after, int limit);
}
