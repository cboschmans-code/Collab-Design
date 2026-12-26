package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.DetectedType;
import java.nio.file.Path;

public interface ContentTypeDetector {
  DetectedType detect(Path file, String declaredType);
}
