package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Everyone who can open a document can comment on it. */
@UseCase
public interface StartThreadUseCase {

  Either<CanvasFailure, CommentThreadView> handle(StartThread command);

  /**
   * @param nodeId null for a point on the page
   */
  record StartThread(
      UUID userId, UUID documentId, String pageId, String nodeId, double x, double y, String body) {

    public StartThread {
      if (!Input.isText(pageId) || !isNode(nodeId) || !Input.isText(body)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, StartThread> validateThenCreate(
        UUID userId,
        UUID documentId,
        String pageId,
        String nodeId,
        double x,
        double y,
        String body) {
      return Validation.combine(
              Input.text(pageId, InvalidField.PAGE),
              isNode(nodeId)
                  ? Validation.<InvalidField, String>valid(nodeId)
                  : Validation.<InvalidField, String>invalid(InvalidField.ANCHOR),
              Input.text(body, InvalidField.COMMENT))
          .ap((validPage, validNode, validBody) ->
              new StartThread(userId, documentId, validPage, validNode, x, y, validBody));
    }

    private static boolean isNode(String nodeId) {
      return nodeId == null || Input.isText(nodeId);
    }
  }
}
