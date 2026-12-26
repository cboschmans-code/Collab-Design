package com.schippernaasttilde.collab.canvas.domain.error;

import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.List;
import java.util.UUID;

/** What can go wrong as expected. Never holds titles or content, because errors may be logged. */
public sealed interface CanvasError {

  sealed interface InvalidInput extends CanvasError {
    record InvalidTitle() implements InvalidInput {}

    record InvalidVersionName() implements InvalidInput {}

    /** The same person or channel twice, or one without an id. */
    record InvalidGrants() implements InvalidInput {}

    /** Even an empty document has a state of two bytes. */
    record EmptyState() implements InvalidInput {}
  }

  /** Every invalid field of one request. */
  record InvalidRequest(List<InvalidInput> errors) implements CanvasError {}

  record NotPermitted() implements CanvasError {}

  /** Also when the caller is not a member. */
  record WorkspaceNotFound() implements CanvasError {}

  sealed interface DocumentError extends CanvasError {
    /** Also when it is deleted, or exists but the caller may not see it. */
    record DocumentNotFound(DocumentId id) implements DocumentError {}

    /** Only a transfer of ownership can lower the owner's access. */
    record OwnerAccessFixed(DocumentId id) implements DocumentError {}

    record TooManyGrants(int max) implements DocumentError {}

    /** No such member of the workspace, or a channel that the caller cannot see. */
    record SubjectNotFound(UUID id) implements DocumentError {}

    record GuestCannotOwn() implements DocumentError {}
  }

  sealed interface SnapshotError extends CanvasError {
    record VersionNotFound(long version) implements SnapshotError {}

    record StaleBaseVersion(long currentVersion) implements SnapshotError {}

    record StateTooLarge(long bytes, long hardLimit) implements SnapshotError {}

    record CollaborationOn(WorkspaceId id) implements SnapshotError {}
  }
}
