package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What the module API offers to other modules, in both roles. */
@UseCase
public interface QueryWorkspaceDirectory {

  Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId);

  Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId);

  boolean shareWorkspace(UUID userId, UUID otherUserId);

  boolean isUnderLegalHold(UUID workspaceId);

  Optional<String> slugOf(UUID workspaceId);

  List<UserSummary> users(Collection<UUID> userIds);

  List<UUID> memberIds(UUID workspaceId);

  List<UUID> memberIdsEvenIfDeleted(UUID workspaceId);

  List<UUID> workspaceIds(UUID userId);
}
