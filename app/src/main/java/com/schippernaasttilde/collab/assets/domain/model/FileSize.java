package com.schippernaasttilde.collab.assets.domain.model;

import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileSize;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record FileSize(long bytes) {

  public FileSize {
    if (bytes < 1) {
      throw new IllegalArgumentException("A file has at least one byte");
    }
  }

  public static Validation<InvalidInput, FileSize> validateThenCreate(long bytes, long maxBytes) {
    return bytes >= 1 && bytes <= maxBytes
        ? Validation.valid(new FileSize(bytes))
        : Validation.invalid(new InvalidFileSize(bytes, maxBytes));
  }
}
