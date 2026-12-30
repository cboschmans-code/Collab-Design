package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ChangeMemberRoleUseCase;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class ChangeMemberRoleHandler implements ChangeMemberRoleUseCase {

  private final MembershipRepository memberships;
  private final WorkspaceAccess access;
  private final MemberChanges changes;

  public ChangeMemberRoleHandler(
      MembershipRepository memberships, WorkspaceAccess access, MemberChanges changes) {
    this.memberships = memberships;
    this.access = access;
    this.changes = changes;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(ChangeMemberRole command) {
    var newRole = Roles.toDomain(command.role());
    return access
        .manager(command.actorId(), command.workspaceId())
        .flatMap(it ->
            changes
                .find(it, command.userId())
                .flatMap(member -> {
                  if (member.role() == newRole) {
                    return Either.right(null);
                  }
                  return RolePolicy.mayGrantOrRemove(it.role(), member.role())
                      .flatMap(ok -> RolePolicy.mayGrantOrRemove(it.role(), newRole))
                      .flatMap(ok -> changes.keepAnOwner(it, member))
                      .flatMap(ok -> {
                        member.changeRole(newRole, new UserId(command.actorId()));
                        memberships.save(member);
                        return changes.finish(it, member);
                      });
                }))
        .mapLeft(AuthFailures::of);
  }
}
