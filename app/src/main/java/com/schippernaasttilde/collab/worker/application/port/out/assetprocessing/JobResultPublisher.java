package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ProcessedAsset;

public interface JobResultPublisher {

  /** Returns when the result is safe, and throws when it is not. */
  void publish(ProcessedAsset result);
}
