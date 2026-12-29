package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.WorkspaceNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** What the auth module knows about workspaces, in the types of this domain. */
@Service("canvasWorkspaces")
public class Workspaces {

  private final WorkspaceMembership membership;

  public Workspaces(WorkspaceMembership membership) {
    this.membership = membership;
  }

  Optional<WorkspaceRole> roleOf(UserId user, WorkspaceId workspace) {
    return membership.roleOf(user.value(), workspace.value()).map(Workspaces::toDomain);
  }

  /** Leaves out who is not a member. */
  Map<UserId, WorkspaceRole> rolesOf(Collection<UserId> users, WorkspaceId workspace) {
    var roles = new HashMap<UserId, WorkspaceRole>();
    membership
        .rolesOf(users.stream().map(UserId::value).toList(), workspace.value())
        .forEach((id, role) -> roles.put(new UserId(id), toDomain(role)));
    return roles;
  }

  Map<UUID, String> namesOf(Collection<UUID> userIds) {
    return membership.namesOf(userIds);
  }

  boolean isUnderLegalHold(UUID workspaceId) {
    return membership.isUnderLegalHold(workspaceId);
  }

  private static WorkspaceRole toDomain(WorkspaceMembership.Role role) {
    return WorkspaceRole.valueOf(role.name());
  }

  /** Someone who is not a member hears that there is no such workspace. */
  Either<CanvasError, WorkspaceRole> requireRole(UserId user, WorkspaceId workspace) {
    return roleOf(user, workspace)
        .<Either<CanvasError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()));
  }
}
