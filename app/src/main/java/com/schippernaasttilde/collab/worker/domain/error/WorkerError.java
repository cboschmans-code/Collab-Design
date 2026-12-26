package com.schippernaasttilde.collab.worker.domain.error;

/** The few failures we expect. The rest is infrastructure: an exception, which is retried. */
public sealed interface WorkerError {

  /** What we should work on is not in storage. */
  record SourceObjectMissing(String objectKey) implements WorkerError {}
}
