package com.schippernaasttilde.collab.worker.adapter.out.imaging;

import java.util.List;
import java.util.Optional;

/** Runs a program of the image. Separate, because in tests libvips runs in a container. */
public interface Programs {

  /**
   * @return what it printed, or empty when it failed
   */
  Optional<String> run(List<String> command);
}
