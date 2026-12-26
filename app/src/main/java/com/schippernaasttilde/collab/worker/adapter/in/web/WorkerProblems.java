package com.schippernaasttilde.collab.worker.adapter.in.web;

import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidPushSubscription;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidQuietHours;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidSearchQuery;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidRequest;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.SourceObjectMissing;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.WorkspaceNotFound;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class WorkerProblems {

  record InvalidField(String field, String code) {}

  private WorkerProblems() {}

  static ErrorResponseException exception(WorkerError error) {
    var problem = of(error);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(WorkerError error) {
    return switch (error) {
      case InvalidRequest it -> invalid(it.errors());
      case InvalidInput it -> invalid(List.of(it));
      case WorkspaceNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND");
      // Only for jobs, which nobody calls over HTTP.
      case SourceObjectMissing it ->
          Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
    };
  }

  private static ProblemDetail invalid(List<InvalidInput> errors) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", errors.stream().map(WorkerProblems::field).toList());
    return problem;
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidQuietHours it -> new InvalidField("quietTo", "INVALID_QUIET_HOURS");
      case InvalidPushSubscription it -> new InvalidField("endpoint", "INVALID_PUSH_SUBSCRIPTION");
      case InvalidSearchQuery it -> new InvalidField("q", "INVALID_SEARCH_QUERY");
    };
  }
}
