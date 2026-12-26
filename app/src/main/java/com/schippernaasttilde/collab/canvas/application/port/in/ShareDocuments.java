package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShareDocuments {

  Either<CanvasError, List<GrantView>> listGrants(UUID userId, UUID documentId);

  Either<CanvasError, Void> replaceGrants(UUID userId, UUID documentId, List<NewGrant> grants);

  /** Takes away what was shared with someone in person before they left the workspace. */
  void forgetMember(UUID userId, UUID workspaceId, Instant leftAt);

  /**
   * @param subjectId may be null for the workspace
   */
  record NewGrant(GrantView.SubjectType type, UUID subjectId, GrantView.Role role) {}
}
