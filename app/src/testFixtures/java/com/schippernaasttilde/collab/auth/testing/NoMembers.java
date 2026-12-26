package com.schippernaasttilde.collab.auth.testing;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** For tests in which nobody belongs to a workspace. */
public class NoMembers implements MemberQueries {

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(UserId userId) {
    return Map.of();
  }

  @Override
  public Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId) {
    return Optional.empty();
  }

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId) {
    return Map.of();
  }

  @Override
  public List<UUID> memberIds(UUID workspaceId) {
    return List.of();
  }

  @Override
  public List<UUID> memberIdsEvenIfDeleted(UUID workspaceId) {
    return List.of();
  }

  @Override
  public List<MemberView> members(UUID workspaceId, String query, UUID after, int limit) {
    return List.of();
  }

  @Override
  public List<UserSummary> users(Collection<UUID> ids) {
    return List.of();
  }

  @Override
  public boolean shareWorkspace(UUID userId, UUID otherUserId) {
    return false;
  }

  @Override
  public List<UserSummary> usersSharingAWorkspace(UUID callerId, Collection<UUID> ids) {
    return List.of();
  }
}
