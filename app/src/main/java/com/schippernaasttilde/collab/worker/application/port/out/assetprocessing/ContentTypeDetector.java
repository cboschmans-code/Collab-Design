package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import java.nio.file.Path;

public interface ContentTypeDetector {
  DetectedType detect(Path file, String declaredType);
}
