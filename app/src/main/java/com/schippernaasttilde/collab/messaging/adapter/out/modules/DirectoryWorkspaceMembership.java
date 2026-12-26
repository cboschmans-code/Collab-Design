package com.schippernaasttilde.collab.messaging.adapter.out.modules;

import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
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
  public List<WorkspaceId> workspacesOf(UserId userId) {
    return directory.workspaceIds(userId.value()).stream().map(WorkspaceId::new).toList();
  }

  @Override
  public boolean exists(WorkspaceId workspaceId) {
    return directory.slugOf(workspaceId.value()).isPresent();
  }

  @Override
  public List<UserId> everyoneIn(WorkspaceId workspaceId) {
    return directory.memberIdsEvenIfDeleted(workspaceId.value()).stream().map(UserId::new).toList();
  }

  @Override
  public boolean areMembers(Collection<UserId> userIds, WorkspaceId workspaceId) {
    return userIds.isEmpty()
        || Set.copyOf(directory.memberIds(workspaceId.value()))
            .containsAll(userIds.stream().map(UserId::value).toList());
  }
}
