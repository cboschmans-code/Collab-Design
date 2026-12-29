package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/**
 * Takes away what was shared with someone in person before they left the workspace. Can be
 * repeated.
 */
@UseCase
public interface ForgetMemberUseCase {

  void handle(ForgetMember command);

  record ForgetMember(UUID userId, UUID workspaceId, Instant leftAt) {}
}
