package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError;
import java.util.List;

/** From the errors of the domain to those of the use cases. No default, so none is forgotten. */
final class CanvasFailures {

  private CanvasFailures() {}

  static CanvasFailure of(CanvasError error) {
    return switch (error) {
      case CanvasError.InvalidRequest it ->
          new CanvasFailure.InvalidRequest(
              it.errors().stream().map(CanvasFailures::field).toList());
      case InvalidInput it -> new CanvasFailure.InvalidRequest(List.of(field(it)));
      case CanvasError.NotPermitted it -> new CanvasFailure.NotPermitted();
      case CanvasError.WorkspaceNotFound it -> new CanvasFailure.WorkspaceNotFound();
      case CanvasError.CommentNotFound it -> new CanvasFailure.CommentNotFound();
      case CanvasError.ThreadResolved it -> new CanvasFailure.ThreadResolved();
      case CanvasError.ExportNotFound it -> new CanvasFailure.ExportNotFound();
      case DocumentError.DocumentNotFound it -> new CanvasFailure.DocumentNotFound();
      case DocumentError.ThumbnailNotFound it -> new CanvasFailure.ThumbnailNotFound();
      case DocumentError.OwnerAccessFixed it -> new CanvasFailure.OwnerAccessFixed();
      case DocumentError.TooManyGrants it -> new CanvasFailure.TooManyGrants();
      case DocumentError.SubjectNotFound it -> new CanvasFailure.SubjectNotFound(it.id());
      case DocumentError.GuestCannotOwn it -> new CanvasFailure.GuestCannotOwn();
      case SnapshotError.VersionNotFound it -> new CanvasFailure.VersionNotFound();
      case SnapshotError.StaleBaseVersion it ->
          new CanvasFailure.StaleBaseVersion(it.currentVersion());
      case SnapshotError.StateTooLarge it -> new CanvasFailure.StateTooLarge();
      case SnapshotError.CollaborationOn it -> new CanvasFailure.CollaborationOn();
    };
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidInput.InvalidTitle it -> InvalidField.TITLE;
      case InvalidInput.InvalidVersionName it -> InvalidField.VERSION_NAME;
      case InvalidInput.InvalidGrants it -> InvalidField.GRANTS;
      case InvalidInput.EmptyState it -> InvalidField.STATE;
      case InvalidInput.InvalidComment it -> InvalidField.COMMENT;
      case InvalidInput.InvalidPage it -> InvalidField.PAGE;
      case InvalidInput.InvalidAnchor it -> InvalidField.ANCHOR;
    };
  }
}
