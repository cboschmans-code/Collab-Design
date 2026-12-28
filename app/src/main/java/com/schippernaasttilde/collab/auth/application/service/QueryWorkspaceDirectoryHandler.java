package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.QueryWorkspaceDirectory;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** A Spring service in both roles, unlike the rest: the worker module asks it too. */
@Service
class QueryWorkspaceDirectoryHandler implements QueryWorkspaceDirectory {

  private final MemberQueries members;
  private final WorkspaceQueries workspaces;

  QueryWorkspaceDirectoryHandler(MemberQueries members, WorkspaceQueries workspaces) {
    this.members = members;
    this.workspaces = workspaces;
  }

  @Override
  public Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId) {
    return members.roleOf(userId, workspaceId);
  }

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId) {
    return members.rolesOf(userIds, workspaceId);
  }

  @Override
  public boolean shareWorkspace(UUID userId, UUID otherUserId) {
    return members.shareWorkspace(userId, otherUserId);
  }

  @Override
  public boolean isUnderLegalHold(UUID workspaceId) {
    return workspaces.isUnderLegalHold(workspaceId);
  }

  @Override
  public Optional<String> slugOf(UUID workspaceId) {
    return workspaces.slugOf(workspaceId);
  }

  @Override
  public List<UserSummary> users(Collection<UUID> userIds) {
    return members.users(userIds);
  }

  @Override
  public List<UUID> memberIds(UUID workspaceId) {
    return members.memberIds(workspaceId);
  }

  @Override
  public List<UUID> memberIdsEvenIfDeleted(UUID workspaceId) {
    return members.memberIdsEvenIfDeleted(workspaceId);
  }

  @Override
  public List<UUID> workspaceIds(UUID userId) {
    return workspaces.workspacesOf(userId).stream().map(WorkspaceView::id).toList();
  }
}
