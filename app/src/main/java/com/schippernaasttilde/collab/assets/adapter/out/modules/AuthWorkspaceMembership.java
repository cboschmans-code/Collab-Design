package com.schippernaasttilde.collab.assets.adapter.out.modules;

import com.schippernaasttilde.collab.assets.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AuthWorkspaceMembership implements WorkspaceMembership {

  private final WorkspaceDirectory directory;

  AuthWorkspaceMembership(WorkspaceDirectory directory) {
    this.directory = directory;
  }

  @Override
  public boolean isMember(UUID userId, UUID workspaceId) {
    return directory.isMember(userId, workspaceId);
  }

  @Override
  public boolean isAdmin(UUID userId, UUID workspaceId) {
    return directory
        .roleOf(userId, workspaceId)
        .filter(it -> it == WorkspaceRole.OWNER || it == WorkspaceRole.ADMIN)
        .isPresent();
  }
}
