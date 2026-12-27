package com.schippernaasttilde.collab.worker.domain.error;

/** The few failures we expect. The rest is infrastructure: an exception, which is retried. */
public sealed interface WorkerError {

  sealed interface InvalidInput extends WorkerError {

    /** They need both a start and an end, which differ. */
    record InvalidQuietHours() implements InvalidInput {}

    /** Also when it is not of a push service that we know. */
    record InvalidPushSubscription() implements InvalidInput {}

    record InvalidSearchQuery() implements InvalidInput {}
  }

  /** Or the caller is not a member. */
  record WorkspaceNotFound() implements WorkerError {}

  /** What we should work on is not in storage. */
  record SourceObjectMissing(String objectKey) implements WorkerError {}
}
