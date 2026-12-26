package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidVersionName;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record VersionName(String value) {

  private static final int MAX_LENGTH = 80;

  public VersionName {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a version name");
    }
  }

  public static Validation<InvalidInput, VersionName> validateThenCreate(String raw) {
    var name = raw == null ? "" : raw.strip();
    return isValid(name)
        ? Validation.valid(new VersionName(name))
        : Validation.invalid(new InvalidVersionName());
  }

  private static boolean isValid(String name) {
    var length = name.codePointCount(0, name.length());
    return length >= 1 && length <= MAX_LENGTH && StorableText.isStorable(name);
  }
}
