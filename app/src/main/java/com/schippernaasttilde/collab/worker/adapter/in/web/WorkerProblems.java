package com.schippernaasttilde.collab.worker.adapter.in.web;

import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidRequest;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.SourceObjectMissing;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.WorkspaceNotFound;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class WorkerProblems {

  record Field(String field, String code) {}

  private WorkerProblems() {}

  /** A command as the use cases take it, or the refusal that says what is wrong with it. */
  static <T> Either<WorkerFailure, T> valid(Validation<Seq<InvalidField>, T> command) {
    return command.toEither().mapLeft(fields -> new InvalidRequest(fields.toJavaList()));
  }

  static ErrorResponseException exception(WorkerFailure failure) {
    var problem = of(failure);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(WorkerFailure failure) {
    return switch (failure) {
      case InvalidRequest it -> invalid(it.fields());
      case WorkspaceNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND");
      // Only for jobs, which nobody calls over HTTP.
      case SourceObjectMissing it ->
          Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
    };
  }

  private static ProblemDetail invalid(List<InvalidField> fields) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", fields.stream().map(WorkerProblems::field).toList());
    return problem;
  }

  private static Field field(InvalidField field) {
    return switch (field) {
      case QUIET_HOURS -> new Field("quietTo", "INVALID_QUIET_HOURS");
      case PUSH_SUBSCRIPTION -> new Field("endpoint", "INVALID_PUSH_SUBSCRIPTION");
      case SEARCH_QUERY -> new Field("q", "INVALID_SEARCH_QUERY");
      case NOTIFICATIONS -> new Field("ids", "INVALID_NOTIFICATIONS");
      // Only for jobs, which nobody calls over HTTP.
      case MENTIONED -> new Field("mentioned", "INVALID_MENTIONED");
      case AUDIENCE -> new Field("audience", "INVALID_AUDIENCE");
      case TITLE -> new Field("title", "INVALID_TITLE");
      case LINK -> new Field("link", "INVALID_LINK");
      case OBJECT_KEY -> new Field("objectKey", "INVALID_OBJECT_KEY");
      case FILE_NAME -> new Field("fileName", "INVALID_FILE_NAME");
      case PAGE -> new Field("pageId", "INVALID_PAGE");
    };
  }
}
