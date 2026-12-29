package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.CollaborationOn;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.CommentNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.ExportNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.GuestCannotOwn;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidRequest;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.NotPermitted;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.OwnerAccessFixed;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.StateTooLarge;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.SubjectNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.ThreadResolved;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.ThumbnailNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.TooManyGrants;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.VersionNotFound;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.WorkspaceNotFound;
import com.schippernaasttilde.collab.shared.web.Problems;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
public final class CanvasProblems {

  record InvalidField(String field, String code) {}

  private CanvasProblems() {}

  /** A command as the use cases take it, or the refusal that says what is wrong with it. */
  public static <T> Either<CanvasFailure, T> valid(
      Validation<Seq<CanvasFailure.InvalidField>, T> command) {
    return command.toEither().mapLeft(fields -> new InvalidRequest(fields.toJavaList()));
  }

  public static ErrorResponseException exception(CanvasFailure failure) {
    var problem = of(failure);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(CanvasFailure failure) {
    return switch (failure) {
      case InvalidRequest it -> invalid(it.fields());
      case NotPermitted it -> Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED");
      case WorkspaceNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND");
      case DocumentNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND");
      case SubjectNotFound it -> subjectNotFound(it);
      case ThumbnailNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "THUMBNAIL_NOT_FOUND");
      case CommentNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND");
      case ThreadResolved it -> Problems.of(HttpStatus.CONFLICT, "THREAD_RESOLVED");
      case ExportNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "EXPORT_NOT_FOUND");
      case OwnerAccessFixed it -> Problems.of(HttpStatus.CONFLICT, "OWNER_ACCESS_FIXED");
      case GuestCannotOwn it -> Problems.of(HttpStatus.CONFLICT, "GUEST_CANNOT_OWN");
      case TooManyGrants it -> Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_GRANTS");
      case VersionNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "VERSION_NOT_FOUND");
      case StaleBaseVersion it -> stale(it);
      case StateTooLarge it -> Problems.of(HttpStatus.CONTENT_TOO_LARGE, "STATE_TOO_LARGE");
      case CollaborationOn it -> Problems.of(HttpStatus.LOCKED, "COLLABORATION_ON");
    };
  }

  private static ProblemDetail subjectNotFound(SubjectNotFound failure) {
    var problem = Problems.of(HttpStatus.NOT_FOUND, "SUBJECT_NOT_FOUND");
    problem.setProperty("subjectId", failure.id());
    return problem;
  }

  private static ProblemDetail stale(StaleBaseVersion failure) {
    var problem = Problems.of(HttpStatus.CONFLICT, "STALE_BASE_VERSION");
    problem.setProperty("currentVersion", failure.currentVersion());
    return problem;
  }

  private static ProblemDetail invalid(List<CanvasFailure.InvalidField> fields) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", fields.stream().map(CanvasProblems::field).toList());
    return problem;
  }

  private static InvalidField field(CanvasFailure.InvalidField invalid) {
    return switch (invalid) {
      case TITLE -> new InvalidField("title", "INVALID_TITLE");
      case VERSION_NAME -> new InvalidField("name", "INVALID_VERSION_NAME");
      case GRANTS -> new InvalidField("items", "INVALID_GRANTS");
      case STATE -> new InvalidField("state", "EMPTY_STATE");
      case COMMENT -> new InvalidField("body", "INVALID_COMMENT");
      case PAGE -> new InvalidField("pageId", "INVALID_PAGE");
      case ANCHOR -> new InvalidField("anchor", "INVALID_ANCHOR");
      case EDITOR_IDS -> new InvalidField("editorIds", "INVALID_EDITOR_IDS");
      case YJS_VERSION -> new InvalidField("yjsVersion", "INVALID_YJS_VERSION");
      case STREAM_ID -> new InvalidField("streamId", "INVALID_STREAM_ID");
      case OBJECT_KEY -> new InvalidField("objectKey", "INVALID_OBJECT_KEY");
      case REASON -> new InvalidField("reason", "INVALID_REASON");
    };
  }
}
