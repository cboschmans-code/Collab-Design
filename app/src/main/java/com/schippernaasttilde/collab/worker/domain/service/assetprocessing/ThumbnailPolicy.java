package com.schippernaasttilde.collab.worker.domain.service.assetprocessing;

import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.DetectedType;
import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ImageSize;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Which files get thumbnails, how large, and where they are stored. */
public final class ThumbnailPolicy {

  /** Longest side in pixels. */
  public static final List<Integer> SIDES = List.of(256, 1024);

  private static final long MAX_PIXELS = 50_000_000;
  private static final Set<String> IMAGES =
      Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

  private ThumbnailPolicy() {}

  /** Trusts the content, never what the browser said: other image formats are riskier to read. */
  public static boolean isImage(DetectedType type) {
    return IMAGES.contains(type.actual());
  }

  public static boolean isPdf(DetectedType type) {
    return type.actual().equals("application/pdf");
  }

  public static boolean isSmallEnough(ImageSize size) {
    return size.pixels() <= MAX_PIXELS;
  }

  /** The assets module finds the right one by the end of the key. */
  public static String key(UUID workspaceId, UUID assetId, int side) {
    return workspaceId + "/" + assetId + "/" + side + ".webp";
  }
}
