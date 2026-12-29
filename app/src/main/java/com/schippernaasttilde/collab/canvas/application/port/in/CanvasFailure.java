package com.schippernaasttilde.collab.canvas.application.port.in;

import java.util.List;
import java.util.UUID;

/** Why a use case refused, for the adapters. The domain has its own errors, in CanvasError. */
public sealed interface CanvasFailure {

  /** Every invalid field of one request, at least one. */
  record InvalidRequest(List<InvalidField> fields) implements CanvasFailure {}

  record NotPermitted() implements CanvasFailure {}

  /** Also when the caller is not a member. */
  record WorkspaceNotFound() implements CanvasFailure {}

  /** Also when the caller may not see the document, or every comment in the thread is deleted. */
  record CommentNotFound() implements CanvasFailure {}

  record ThreadResolved() implements CanvasFailure {}

  /** Also when someone else asked for it, or it has expired. */
  record ExportNotFound() implements CanvasFailure {}

  /** Also when it is deleted, or exists but the caller may not see it. */
  record DocumentNotFound() implements CanvasFailure {}

  record ThumbnailNotFound() implements CanvasFailure {}

  /** Only a transfer of ownership can lower the owner's access. */
  record OwnerAccessFixed() implements CanvasFailure {}

  record TooManyGrants() implements CanvasFailure {}

  /** No such member of the workspace, or a channel that the caller cannot see. */
  record SubjectNotFound(UUID id) implements CanvasFailure {}

  record GuestCannotOwn() implements CanvasFailure {}

  record VersionNotFound() implements CanvasFailure {}

  record StaleBaseVersion(long currentVersion) implements CanvasFailure {}

  record StateTooLarge() implements CanvasFailure {}

  record CollaborationOn() implements CanvasFailure {}

  enum InvalidField {
    TITLE,
    VERSION_NAME,
    GRANTS,
    STATE,
    COMMENT,
    PAGE,
    ANCHOR,
    EDITOR_IDS,
    YJS_VERSION,
    STREAM_ID,
    /** From the worker, like the next one. */
    OBJECT_KEY,
    REASON
  }
}
