package com.schippernaasttilde.collab.worker.domain.service.canvasrender;

import java.util.Set;

/** Which file of a picture goes into an export. A thumbnail always shows the small one. */
public final class PicturePolicy {

  /** The rest is drawn from its thumbnail, or the browser that draws runs out of memory. */
  private static final long MAX_BYTES = 20 * 1024 * 1024;

  private static final Set<String> IMAGES =
      Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

  private PicturePolicy() {}

  /**
   * @param hasThumbnail without one it has too many pixels, or is damaged
   */
  public static boolean showsOriginal(String contentType, long sizeBytes, boolean hasThumbnail) {
    return hasThumbnail && sizeBytes <= MAX_BYTES && IMAGES.contains(contentType);
  }
}
