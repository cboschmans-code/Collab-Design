package com.schippernaasttilde.collab.worker.application.service;

import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import java.util.List;

/**
 * From the errors of the domain to those of the use cases. No default, so none is forgotten. Public
 * because each capability has its own package.
 */
public final class WorkerFailures {

  private WorkerFailures() {}

  public static WorkerFailure of(WorkerError error) {
    return switch (error) {
      case InvalidInput it -> new WorkerFailure.InvalidRequest(List.of(field(it)));
      case WorkerError.WorkspaceNotFound it -> new WorkerFailure.WorkspaceNotFound();
      case WorkerError.SourceObjectMissing it ->
          new WorkerFailure.SourceObjectMissing(it.objectKey());
    };
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidInput.InvalidQuietHours it -> InvalidField.QUIET_HOURS;
      case InvalidInput.InvalidPushSubscription it -> InvalidField.PUSH_SUBSCRIPTION;
      case InvalidInput.InvalidSearchQuery it -> InvalidField.SEARCH_QUERY;
    };
  }
}
