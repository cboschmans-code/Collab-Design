package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Map;
import java.util.UUID;

public interface MemberQueries {

  /** By workspace id, without deleted workspaces. */
  Map<UUID, WorkspaceRole> rolesOf(UserId userId);
}
