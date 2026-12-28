package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.WorkspaceNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** What the auth module knows about workspaces, in the types of this domain. */
@Service
public class Workspaces {

  private final WorkspaceMembership membership;

  public Workspaces(WorkspaceMembership membership) {
    this.membership = membership;
  }

  Optional<WorkspaceRole> roleOf(UserId user, WorkspaceId workspace) {
    return membership
        .roleOf(user.value(), workspace.value())
        .map(it -> WorkspaceRole.valueOf(it.name()));
  }

  List<UUID> idsOf(UUID userId) {
    return membership.workspacesOf(userId);
  }

  /** False for a deleted workspace. */
  boolean exists(UUID workspaceId) {
    return membership.exists(workspaceId);
  }

  /** Also of a deleted workspace. */
  List<UUID> everyoneIn(UUID workspaceId) {
    return membership.everyoneIn(workspaceId);
  }

  boolean areMembers(Collection<UserId> users, WorkspaceId workspace) {
    return membership.areMembers(users.stream().map(UserId::value).toList(), workspace.value());
  }

  /** Someone who is not a member hears that there is no such workspace. */
  Either<MessagingError, WorkspaceRole> requireRole(UserId user, WorkspaceId workspace) {
    return roleOf(user, workspace)
        .<Either<MessagingError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()));
  }
}
