package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import java.util.Collection;
import java.util.Optional;

public interface WorkspaceMembership {

  Optional<WorkspaceRole> roleOf(UserId userId, WorkspaceId workspaceId);

  boolean areMembers(Collection<UserId> userIds, WorkspaceId workspaceId);
}
