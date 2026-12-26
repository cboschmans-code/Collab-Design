package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ImageSize;
import java.nio.file.Path;
import java.util.Optional;

/** Answers with nothing when it cannot read the file: such a file is not a failed job. */
public interface Thumbnailer {

  Optional<ImageSize> sizeOf(Path image);

  /**
   * @return whether there is an image now
   */
  boolean drawFirstPage(Path pdf, Path image);

  /**
   * @param longestSide in pixels; smaller images keep their size
   * @return whether there is a thumbnail now
   */
  boolean shrink(Path image, int longestSide, Path thumbnail);
}
