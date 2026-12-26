package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceMembership {

  Optional<WorkspaceRole> roleOf(UserId userId, WorkspaceId workspaceId);

  /** Leaves out who is not a member. */
  Map<UserId, WorkspaceRole> rolesOf(Collection<UserId> userIds, WorkspaceId workspaceId);

  /** By user id. */
  Map<UUID, String> namesOf(Collection<UUID> userIds);

  boolean isUnderLegalHold(WorkspaceId workspaceId);
}
