package com.schippernaasttilde.collab.canvas.adapter.out.modules;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component("canvasWorkspaceMembership")
class DirectoryWorkspaceMembership implements WorkspaceMembership {

  private final WorkspaceDirectory directory;

  DirectoryWorkspaceMembership(WorkspaceDirectory directory) {
    this.directory = directory;
  }

  @Override
  public Optional<Role> roleOf(UUID userId, UUID workspaceId) {
    return directory.roleOf(userId, workspaceId).map(it -> Role.valueOf(it.name()));
  }

  @Override
  public Map<UUID, Role> rolesOf(Collection<UUID> userIds, UUID workspaceId) {
    var roles = new HashMap<UUID, Role>();
    directory
        .rolesOf(userIds, workspaceId)
        .forEach((id, role) -> roles.put(id, Role.valueOf(role.name())));
    return roles;
  }

  @Override
  public Map<UUID, String> namesOf(Collection<UUID> userIds) {
    return directory.users(userIds).stream()
        .collect(Collectors.toMap(UserSummary::id, UserSummary::displayName));
  }

  @Override
  public boolean isUnderLegalHold(UUID workspaceId) {
    return directory.isUnderLegalHold(workspaceId);
  }
}
