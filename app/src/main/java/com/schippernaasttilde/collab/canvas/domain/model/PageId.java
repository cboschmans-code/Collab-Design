package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidPage;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** A page in the Yjs document. We cannot tell whether it exists. */
@ValueObject
public record PageId(String value) {

  private static final int MAX_LENGTH = 64;

  public PageId {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a page id");
    }
  }

  public static Validation<InvalidInput, PageId> validateThenCreate(String raw) {
    return isValid(raw) ? Validation.valid(new PageId(raw)) : Validation.invalid(new InvalidPage());
  }

  static boolean isValid(String id) {
    return id != null && !id.isBlank() && id.length() <= MAX_LENGTH && StorableText.isStorable(id);
  }
}
