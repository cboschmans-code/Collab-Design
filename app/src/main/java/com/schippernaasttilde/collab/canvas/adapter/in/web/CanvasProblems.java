package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.CommentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.GuestCannotOwn;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.OwnerAccessFixed;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.SubjectNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.ThumbnailNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.TooManyGrants;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.ExportNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.EmptyState;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidAnchor;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidComment;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidGrants;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidPage;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidTitle;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidVersionName;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.CollaborationOn;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StateTooLarge;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.ThreadResolved;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.WorkspaceNotFound;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
public final class CanvasProblems {

  record InvalidField(String field, String code) {}

  private CanvasProblems() {}

  public static ErrorResponseException exception(CanvasError error) {
    var problem = of(error);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(CanvasError error) {
    return switch (error) {
      case InvalidRequest it -> invalid(it.errors());
      case InvalidInput it -> invalid(List.of(it));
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

  private static ProblemDetail subjectNotFound(SubjectNotFound error) {
    var problem = Problems.of(HttpStatus.NOT_FOUND, "SUBJECT_NOT_FOUND");
    problem.setProperty("subjectId", error.id());
    return problem;
  }

  private static ProblemDetail stale(StaleBaseVersion error) {
    var problem = Problems.of(HttpStatus.CONFLICT, "STALE_BASE_VERSION");
    problem.setProperty("currentVersion", error.currentVersion());
    return problem;
  }

  private static ProblemDetail invalid(List<InvalidInput> errors) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", errors.stream().map(CanvasProblems::field).toList());
    return problem;
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidTitle it -> new InvalidField("title", "INVALID_TITLE");
      case InvalidVersionName it -> new InvalidField("name", "INVALID_VERSION_NAME");
      case InvalidGrants it -> new InvalidField("items", "INVALID_GRANTS");
      case EmptyState it -> new InvalidField("state", "EMPTY_STATE");
      case InvalidComment it -> new InvalidField("body", "INVALID_COMMENT");
      case InvalidPage it -> new InvalidField("pageId", "INVALID_PAGE");
      case InvalidAnchor it -> new InvalidField("anchor", "INVALID_ANCHOR");
    };
  }
}
