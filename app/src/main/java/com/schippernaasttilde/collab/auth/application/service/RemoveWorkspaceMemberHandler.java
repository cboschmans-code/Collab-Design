package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RemoveWorkspaceMemberUseCase;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class RemoveWorkspaceMemberHandler implements RemoveWorkspaceMemberUseCase {

  private final MembershipRepository memberships;
  private final WorkspaceAccess access;
  private final MemberChanges changes;

  public RemoveWorkspaceMemberHandler(
      MembershipRepository memberships, WorkspaceAccess access, MemberChanges changes) {
    this.memberships = memberships;
    this.access = access;
    this.changes = changes;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(RemoveWorkspaceMember command) {
    var leaving = command.actorId().equals(command.userId());
    return (leaving
            ? access.member(command.actorId(), command.workspaceId())
            : access.manager(command.actorId(), command.workspaceId()))
        .flatMap(it ->
            changes
                .find(it, command.userId())
                .flatMap(member ->
                    (leaving
                            ? Either.<AuthError, Void>right(null)
                            : RolePolicy.mayGrantOrRemove(it.role(), member.role()))
                        .flatMap(ok -> changes.keepAnOwner(it, member))
                        .flatMap(ok -> {
                          member.leave(new UserId(command.actorId()));
                          memberships.delete(member);
                          return changes.finish(it, member);
                        })))
        .mapLeft(AuthFailures::of);
  }
}
