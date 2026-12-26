package com.schippernaasttilde.collab.auth;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceDirectory {

  Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId);

  /** Leaves out who is not a member. */
  Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId);

  boolean isMember(UUID userId, UUID workspaceId);

  /** Also true for the same user, when they belong to a workspace. */
  boolean shareWorkspace(UUID userId, UUID otherUserId);

  boolean isUnderLegalHold(UUID workspaceId);

  /** For links into the web app. Empty for a deleted workspace. */
  Optional<String> slugOf(UUID workspaceId);

  /** Accepts at most 500 ids. */
  List<UserSummary> users(Collection<UUID> userIds);

  List<UUID> memberIds(UUID workspaceId);

  /** Also of a deleted workspace: to tell them about it, never to let them in. */
  List<UUID> memberIdsEvenIfDeleted(UUID workspaceId);

  /** The workspaces someone is a member of now, which their token may not list yet. */
  List<UUID> workspaceIds(UUID userId);
}
