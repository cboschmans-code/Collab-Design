package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import io.vavr.control.Either;
import java.util.UUID;

/** Loads a workspace for someone who acts in it. Others do not learn that it exists. */
public class WorkspaceAccess {

  record Access(Workspace workspace, Role role) {}

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;

  public WorkspaceAccess(WorkspaceRepository workspaces, MembershipRepository memberships) {
    this.workspaces = workspaces;
    this.memberships = memberships;
  }

  Either<AuthError, Access> member(UUID actorId, UUID workspaceId) {
    var id = new WorkspaceId(workspaceId);
    return workspaces
        .findById(id)
        .filter(it -> !it.isDeleted())
        .flatMap(workspace ->
            memberships
                .findById(new MembershipId(id, new UserId(actorId)))
                .map(membership -> new Access(workspace, membership.role())))
        .<Either<AuthError, Access>>map(Either::right)
        .orElseGet(() -> Either.left(new NotFound()));
  }

  /** An owner or admin. */
  Either<AuthError, Access> manager(UUID actorId, UUID workspaceId) {
    return member(actorId, workspaceId)
        .flatMap(access -> RolePolicy.mayManage(access.role()).map(ok -> access));
  }

  Either<AuthError, Access> owner(UUID actorId, UUID workspaceId) {
    return member(actorId, workspaceId)
        .flatMap(access -> RolePolicy.mayActAsOwner(access.role()).map(ok -> access));
  }
}
