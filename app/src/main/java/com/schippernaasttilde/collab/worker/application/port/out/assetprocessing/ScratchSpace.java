package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import java.nio.file.Path;

/** For files that are only needed during a job. */
public interface ScratchSpace {

  interface Scratch extends AutoCloseable {

    /** Does not exist yet. */
    Path file(String name);

    /** Removes everything. */
    @Override
    void close();
  }

  Scratch open();
}
