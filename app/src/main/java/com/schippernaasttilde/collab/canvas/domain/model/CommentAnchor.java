package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidAnchor;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Where a thread is pinned.
 *
 * @param nodeId null for a point on the page; otherwise the point is relative to this node
 */
@ValueObject
public record CommentAnchor(String nodeId, double x, double y) {

  public CommentAnchor {
    if (!isValid(nodeId, x, y)) {
      throw new IllegalArgumentException("Not an anchor");
    }
  }

  public static Validation<InvalidInput, CommentAnchor> validateThenCreate(
      String nodeId, double x, double y) {
    return isValid(nodeId, x, y)
        ? Validation.valid(new CommentAnchor(nodeId, x, y))
        : Validation.invalid(new InvalidAnchor());
  }

  private static boolean isValid(String nodeId, double x, double y) {
    return (nodeId == null || PageId.isValid(nodeId)) && Double.isFinite(x) && Double.isFinite(y);
  }
}
