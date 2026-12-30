package com.schippernaasttilde.collab.worker.application.port.in;

import java.util.List;

/** Why a use case refused, for the adapters. The domain has its own errors, in WorkerError. */
public sealed interface WorkerFailure {

  /** Every invalid field of one request, at least one. */
  record InvalidRequest(List<InvalidField> fields) implements WorkerFailure {}

  /** Or the caller is not a member. */
  record WorkspaceNotFound() implements WorkerFailure {}

  /** What we should work on is not in storage. */
  record SourceObjectMissing(String objectKey) implements WorkerFailure {}

  enum InvalidField {
    QUIET_HOURS,
    PUSH_SUBSCRIPTION,
    SEARCH_QUERY,
    NOTIFICATIONS,
    MENTIONED,
    AUDIENCE,
    TITLE,
    LINK,
    OBJECT_KEY,
    FILE_NAME,
    PAGE
  }
}
