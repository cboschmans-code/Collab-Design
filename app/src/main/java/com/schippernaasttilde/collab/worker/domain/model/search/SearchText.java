package com.schippernaasttilde.collab.worker.domain.model.search;

import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidSearchQuery;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** What someone typed in the search box. */
@ValueObject
public record SearchText(String value) {

  private static final int MAX_LENGTH = 200;

  public SearchText {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a search text");
    }
  }

  public static Validation<InvalidInput, SearchText> validateThenCreate(String raw) {
    // PostgreSQL has no text with a zero character.
    var text = raw == null ? "" : raw.replace("\0", "").strip();
    return isValid(text)
        ? Validation.valid(new SearchText(text))
        : Validation.invalid(new InvalidSearchQuery());
  }

  private static boolean isValid(String text) {
    return !text.isEmpty() && text.length() <= MAX_LENGTH && text.indexOf('\0') < 0;
  }
}
