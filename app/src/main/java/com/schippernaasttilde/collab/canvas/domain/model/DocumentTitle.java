package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidTitle;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record DocumentTitle(String value) {

  private static final int MAX_LENGTH = 120;
  private static final String COPY = " (copy)";

  public DocumentTitle {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a title");
    }
  }

  public static Validation<InvalidInput, DocumentTitle> validateThenCreate(String raw) {
    var title = raw == null ? "" : raw.strip();
    return isValid(title)
        ? Validation.valid(new DocumentTitle(title))
        : Validation.invalid(new InvalidTitle());
  }

  private static boolean isValid(String title) {
    var length = title.codePointCount(0, title.length());
    return length >= 1 && length <= MAX_LENGTH && StorableText.isStorable(title);
  }

  public DocumentTitle forCopy() {
    var room = MAX_LENGTH - COPY.length();
    var kept =
        value.codePointCount(0, value.length()) <= room
            ? value
            : value.substring(0, value.offsetByCodePoints(0, room));
    return new DocumentTitle(kept.strip() + COPY);
  }

  /** Titles do not belong in logs. */
  @Override
  public String toString() {
    return "DocumentTitle[" + value.length() + " characters]";
  }
}
