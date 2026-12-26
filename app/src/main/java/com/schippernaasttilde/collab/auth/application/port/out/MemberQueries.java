package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Deleted workspaces have no members here. */
public interface MemberQueries {

  Map<UUID, WorkspaceRole> rolesOf(UserId userId);

  Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId);

  /** Leaves out who is not a member. */
  Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId);

  List<UUID> memberIds(UUID workspaceId);

  List<UUID> memberIdsEvenIfDeleted(UUID workspaceId);

  /** See ManageMembers. */
  List<MemberView> members(UUID workspaceId, String query, UUID after, int limit);

  List<UserSummary> users(Collection<UUID> ids);

  boolean shareWorkspace(UUID userId, UUID otherUserId);

  List<UserSummary> usersSharingAWorkspace(UUID callerId, Collection<UUID> ids);
}
