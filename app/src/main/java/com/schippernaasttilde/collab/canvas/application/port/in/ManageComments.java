package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

/** Everyone who can open a document can comment on it. */
public interface ManageComments {

  /**
   * @param resolved only those, or only the open ones; null for all
   * @param after the last one of the page before, or null
   */
  Either<CanvasError, List<CommentThreadView>> list(
      UUID userId, UUID documentId, Boolean resolved, UUID after, int limit);

  Either<CanvasError, CommentThreadView> create(NewThread thread);

  Either<CanvasError, CommentThreadView.CommentView> reply(UUID userId, UUID threadId, String body);

  Either<CanvasError, Void> edit(UUID userId, UUID threadId, UUID commentId, String body);

  Either<CanvasError, Void> delete(UUID userId, UUID threadId, UUID commentId);

  Either<CanvasError, Void> setResolved(UUID userId, UUID threadId, boolean resolved);

  /**
   * @param nodeId null for a point on the page
   */
  record NewThread(
      UUID userId,
      UUID documentId,
      String pageId,
      String nodeId,
      double x,
      double y,
      String body) {}
}
