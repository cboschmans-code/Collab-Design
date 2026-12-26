package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidComment;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record CommentBody(String value) {

  private static final int MAX_LENGTH = 5_000;

  public CommentBody {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a comment");
    }
  }

  public static Validation<InvalidInput, CommentBody> validateThenCreate(String raw) {
    var body = raw == null ? "" : raw.strip();
    return isValid(body)
        ? Validation.valid(new CommentBody(body))
        : Validation.invalid(new InvalidComment());
  }

  private static boolean isValid(String body) {
    var length = body.codePointCount(0, body.length());
    return length >= 1 && length <= MAX_LENGTH && StorableText.isStorable(body);
  }

  /** Comments do not belong in logs. */
  @Override
  public String toString() {
    return "CommentBody[" + value.length() + " characters]";
  }
}
