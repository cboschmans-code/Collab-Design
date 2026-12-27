package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import java.nio.file.Path;

public interface VirusScanner {

  /** Throws when there is no answer: a file is only clean when the scanner says so. */
  ScanVerdict scan(Path file);
}
