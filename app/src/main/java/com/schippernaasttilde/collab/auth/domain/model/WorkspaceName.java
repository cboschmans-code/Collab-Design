package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidWorkspaceName;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record WorkspaceName(String value) {

  public WorkspaceName {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a valid WorkspaceName");
    }
  }

  public static Validation<InvalidInput, WorkspaceName> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw.strip();
    return isValid(value)
        ? Validation.valid(new WorkspaceName(value))
        : Validation.invalid(new InvalidWorkspaceName());
  }

  private static boolean isValid(String value) {
    return !value.isBlank()
        && value.length() <= 80
        && value.chars().noneMatch(Character::isISOControl);
  }
}
