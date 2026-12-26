package com.schippernaasttilde.collab.canvas.adapter.out.modules;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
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
  public Optional<WorkspaceRole> roleOf(UserId userId, WorkspaceId workspaceId) {
    return directory
        .roleOf(userId.value(), workspaceId.value())
        .map(it -> WorkspaceRole.valueOf(it.name()));
  }

  @Override
  public Map<UserId, WorkspaceRole> rolesOf(Collection<UserId> userIds, WorkspaceId workspaceId) {
    var roles = new HashMap<UserId, WorkspaceRole>();
    directory
        .rolesOf(userIds.stream().map(UserId::value).toList(), workspaceId.value())
        .forEach((id, role) -> roles.put(new UserId(id), WorkspaceRole.valueOf(role.name())));
    return roles;
  }

  @Override
  public Map<UUID, String> namesOf(Collection<UUID> userIds) {
    return directory.users(userIds).stream()
        .collect(Collectors.toMap(UserSummary::id, UserSummary::displayName));
  }

  @Override
  public boolean isUnderLegalHold(WorkspaceId workspaceId) {
    return directory.isUnderLegalHold(workspaceId.value());
  }
}
