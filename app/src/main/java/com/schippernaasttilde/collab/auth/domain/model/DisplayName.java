package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidDisplayName;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record DisplayName(String value) {

  public static final int MAX_LENGTH = 80;

  public DisplayName {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a display name");
    }
  }

  public static Validation<InvalidInput, DisplayName> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw.strip();
    return isValid(value)
        ? Validation.valid(new DisplayName(value))
        : Validation.invalid(new InvalidDisplayName());
  }

  private static boolean isValid(String value) {
    return !value.isBlank()
        && value.length() <= MAX_LENGTH
        && value.chars().noneMatch(Character::isISOControl);
  }
}
