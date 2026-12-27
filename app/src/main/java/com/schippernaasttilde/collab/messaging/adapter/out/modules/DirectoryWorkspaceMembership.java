package com.schippernaasttilde.collab.messaging.adapter.out.modules;

import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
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
  public List<UUID> workspacesOf(UUID userId) {
    return directory.workspaceIds(userId);
  }

  @Override
  public boolean exists(UUID workspaceId) {
    return directory.slugOf(workspaceId).isPresent();
  }

  @Override
  public List<UUID> everyoneIn(UUID workspaceId) {
    return directory.memberIdsEvenIfDeleted(workspaceId);
  }

  @Override
  public boolean areMembers(Collection<UUID> userIds, UUID workspaceId) {
    return userIds.isEmpty() || Set.copyOf(directory.memberIds(workspaceId)).containsAll(userIds);
  }
}
