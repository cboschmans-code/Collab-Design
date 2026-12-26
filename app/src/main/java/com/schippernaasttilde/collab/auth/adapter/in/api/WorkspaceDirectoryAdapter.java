package com.schippernaasttilde.collab.auth.adapter.in.api;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.QueryWorkspaceDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class WorkspaceDirectoryAdapter implements WorkspaceDirectory {

  private static final int MAX_USERS = 500;

  private final QueryWorkspaceDirectory directory;

  WorkspaceDirectoryAdapter(QueryWorkspaceDirectory directory) {
    this.directory = directory;
  }

  @Override
  public Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId) {
    return directory.roleOf(userId, workspaceId);
  }

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId) {
    return directory.rolesOf(userIds, workspaceId);
  }

  @Override
  public boolean isMember(UUID userId, UUID workspaceId) {
    return roleOf(userId, workspaceId).isPresent();
  }

  @Override
  public boolean shareWorkspace(UUID userId, UUID otherUserId) {
    return directory.shareWorkspace(userId, otherUserId);
  }

  @Override
  public boolean isUnderLegalHold(UUID workspaceId) {
    return directory.isUnderLegalHold(workspaceId);
  }

  @Override
  public Optional<String> slugOf(UUID workspaceId) {
    return directory.slugOf(workspaceId);
  }

  @Override
  public List<UserSummary> users(Collection<UUID> userIds) {
    if (userIds.size() > MAX_USERS) {
      throw new IllegalArgumentException("Ask for at most " + MAX_USERS + " users at a time");
    }
    return directory.users(userIds);
  }

  @Override
  public List<UUID> memberIds(UUID workspaceId) {
    return directory.memberIds(workspaceId);
  }

  @Override
  public List<UUID> memberIdsEvenIfDeleted(UUID workspaceId) {
    return directory.memberIdsEvenIfDeleted(workspaceId);
  }

  @Override
  public List<UUID> workspaceIds(UUID userId) {
    return directory.workspaceIds(userId);
  }
}
