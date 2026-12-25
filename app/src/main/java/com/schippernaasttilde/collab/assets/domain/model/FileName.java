package com.schippernaasttilde.collab.assets.domain.model;

import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileName;
import com.schippernaasttilde.collab.assets.domain.service.FileNameSanitizer;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** Only ever used in Content-Disposition, never in an object key. */
@ValueObject
public record FileName(String value) {

  public FileName {
    if (!FileNameSanitizer.sanitize(value).equals(value) || !isValid(value)) {
      throw new IllegalArgumentException("Not a file name");
    }
  }

  public static Validation<InvalidInput, FileName> validateThenCreate(String raw) {
    var value = FileNameSanitizer.sanitize(raw == null ? "" : raw);
    return isValid(value)
        ? Validation.valid(new FileName(value))
        : Validation.invalid(new InvalidFileName());
  }

  private static boolean isValid(String value) {
    return value.chars().anyMatch(it -> it != '.');
  }
}
