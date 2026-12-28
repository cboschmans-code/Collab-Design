package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

/** Everyone who can open a document can comment on it. */
@UseCase
public interface ManageComments {

  /**
   * @param resolved only those, or only the open ones; null for all
   * @param after the last one of the page before, or null
   */
  Either<CanvasFailure, List<CommentThreadView>> list(
      UUID userId, UUID documentId, Boolean resolved, UUID after, int limit);

  Either<CanvasFailure, CommentThreadView> create(NewThread thread);

  Either<CanvasFailure, CommentThreadView.CommentView> reply(
      UUID userId, UUID threadId, String body);

  Either<CanvasFailure, Void> edit(UUID userId, UUID threadId, UUID commentId, String body);

  Either<CanvasFailure, Void> delete(UUID userId, UUID threadId, UUID commentId);

  Either<CanvasFailure, Void> setResolved(UUID userId, UUID threadId, boolean resolved);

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
