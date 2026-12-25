package com.schippernaasttilde.collab.shared.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** Pagination cursors: opaque to clients, a list of values to us. */
public final class Cursors {

  private Cursors() {}

  public static String encode(String... values) {
    var encoder = java.util.Base64.getUrlEncoder().withoutPadding();
    return java.util.Arrays.stream(values)
        .map(it -> encoder.encodeToString(it.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        .collect(java.util.stream.Collectors.joining("."));
  }

  /** Reads what {@link #encode} made of the same number of values. Anything else is a 400. */
  public static <T> T decode(String cursor, int size, Function<List<String>, T> read) {
    try {
      var decoder = java.util.Base64.getUrlDecoder();
      var values =
          java.util.Arrays.stream(cursor.split("\\.", -1))
              .map(it -> new String(decoder.decode(it), java.nio.charset.StandardCharsets.UTF_8))
              .toList();
      if (values.size() == size) {
        return read.apply(values);
      }
    } catch (IllegalArgumentException | java.time.DateTimeException e) {
      // Not one of ours: handled below.
    }
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CURSOR");
    throw new ErrorResponseException(HttpStatus.BAD_REQUEST, problem, null);
  }
}
