package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.UUID;

/**
 * Checks projections against the schema. They come from browsers, so nothing in them is trusted.
 */
public interface ProjectionInspector {

  /**
   * @param json as it can be stored
   * @param plainText the names and texts in it, at most 100 KB
   */
  record Inspected(String json, int schemaVersion, String plainText) {}

  /** Empty when it is missing, too large or not valid. */
  Optional<Inspected> inspect(UUID documentId, byte[] projection);

  /** The names and texts in a projection that was stored before. */
  String plainText(String storedProjection);
}
