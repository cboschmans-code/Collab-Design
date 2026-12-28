package com.schippernaasttilde.collab.shared.usecase;

import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * What commands check of raw input: whether it is there. Limits and allowed characters are rules of
 * the domain.
 */
public final class Input {

  private Input() {}

  public static boolean isText(String raw) {
    return raw != null && !raw.isBlank();
  }

  public static boolean areIds(Collection<UUID> raw) {
    return raw != null && raw.stream().noneMatch(Objects::isNull);
  }

  public static <E> Validation<E, String> text(String raw, E error) {
    return isText(raw) ? Validation.valid(raw) : Validation.invalid(error);
  }

  /** Without repeats, in the same order. */
  public static <E> Validation<E, Set<UUID>> ids(Collection<UUID> raw, E error) {
    return areIds(raw)
        ? Validation.valid(Collections.unmodifiableSet(new LinkedHashSet<>(raw)))
        : Validation.invalid(error);
  }
}
