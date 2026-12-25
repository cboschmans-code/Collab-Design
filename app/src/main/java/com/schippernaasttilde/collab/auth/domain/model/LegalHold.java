package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidLegalHoldReason;
import io.vavr.control.Validation;
import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

/** While it is set, nothing of the workspace may be deleted for good. */
@ValueObject
public record LegalHold(String reason, UserId setBy, Instant setAt) {

  private static final int MAX_REASON = 500;

  public LegalHold {
    if (!isValid(reason)) {
      throw new IllegalArgumentException("A legal hold needs a reason");
    }
  }

  public static Validation<InvalidInput, LegalHold> validateThenCreate(
      String reason, UserId setBy, Instant setAt) {
    var value = reason == null ? "" : reason.strip();
    return isValid(value)
        ? Validation.valid(new LegalHold(value, setBy, setAt))
        : Validation.invalid(new InvalidLegalHoldReason());
  }

  private static boolean isValid(String reason) {
    return !reason.isBlank() && reason.length() <= MAX_REASON;
  }
}
