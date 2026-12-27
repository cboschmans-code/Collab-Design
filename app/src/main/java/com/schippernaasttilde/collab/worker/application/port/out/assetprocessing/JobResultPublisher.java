package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

public interface JobResultPublisher {

  /** Returns when the result is safe, and throws when it is not. */
  void publish(ProcessedAsset result);
}
