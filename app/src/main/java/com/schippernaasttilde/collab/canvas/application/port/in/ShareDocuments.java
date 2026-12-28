package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@UseCase
public interface ShareDocuments {

  Either<CanvasFailure, List<GrantView>> listGrants(UUID userId, UUID documentId);

  Either<CanvasFailure, Void> replaceGrants(UUID userId, UUID documentId, List<NewGrant> grants);

  /** Takes away what was shared with someone in person before they left the workspace. */
  void forgetMember(UUID userId, UUID workspaceId, Instant leftAt);

  /**
   * @param subjectId may be null for the workspace
   */
  record NewGrant(GrantView.SubjectType type, UUID subjectId, GrantView.Role role) {}
}
