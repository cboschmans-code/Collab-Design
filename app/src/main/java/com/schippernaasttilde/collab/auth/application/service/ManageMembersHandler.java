package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ManageMembers;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceAccess.Access;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.auth.domain.service.OwnershipPolicy;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class ManageMembersHandler implements ManageMembers {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceAccess access;
  private final MemberQueries queries;
  private final WorkspaceEventRecorder recorder;
  private final Clock clock;

  public ManageMembersHandler(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceAccess access,
      MemberQueries queries,
      WorkspaceEventRecorder recorder,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.access = access;
    this.queries = queries;
    this.recorder = recorder;
    this.clock = clock;
  }

  @Override
  public Either<AuthFailure, List<MemberView>> listMembers(
      UUID actorId, UUID workspaceId, String query, UUID after, int limit) {
    return access
        .member(actorId, workspaceId)
        .map(it -> queries.members(workspaceId, query, after, limit))
        .mapLeft(AuthFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> changeRole(
      UUID actorId, UUID workspaceId, UUID userId, WorkspaceRole role) {
    var newRole = Roles.toDomain(role);
    return access
        .manager(actorId, workspaceId)
        .flatMap(it ->
            find(it, userId)
                .flatMap(member -> {
                  if (member.role() == newRole) {
                    return Either.right(null);
                  }
                  return RolePolicy.mayGrantOrRemove(it.role(), member.role())
                      .flatMap(ok -> RolePolicy.mayGrantOrRemove(it.role(), newRole))
                      .flatMap(ok -> keepAnOwner(it, member))
                      .flatMap(ok -> {
                        member.changeRole(newRole, new UserId(actorId));
                        memberships.save(member);
                        return finish(it, member);
                      });
                }))
        .mapLeft(AuthFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> remove(UUID actorId, UUID workspaceId, UUID userId) {
    var leaving = actorId.equals(userId);
    return (leaving ? access.member(actorId, workspaceId) : access.manager(actorId, workspaceId))
        .flatMap(it ->
            find(it, userId)
                .flatMap(member ->
                    (leaving
                            ? Either.<AuthError, Void>right(null)
                            : RolePolicy.mayGrantOrRemove(it.role(), member.role()))
                        .flatMap(ok -> keepAnOwner(it, member))
                        .flatMap(ok -> {
                          member.leave(new UserId(actorId));
                          memberships.delete(member);
                          return finish(it, member);
                        })))
        .mapLeft(AuthFailures::of);
  }

  private Either<AuthError, Membership> find(Access it, UUID userId) {
    return memberships
        .findById(new MembershipId(it.workspace().id(), new UserId(userId)))
        .<Either<AuthError, Membership>>map(Either::right)
        .orElseGet(() -> Either.left(new NotFound()));
  }

  private Either<AuthError, Void> keepAnOwner(Access it, Membership member) {
    return OwnershipPolicy.mayLose(member.role(), memberships.countOwners(it.workspace().id()));
  }

  private Either<AuthError, Void> finish(Access it, Membership member) {
    it.workspace().membersChanged(clock.instant());
    workspaces.save(it.workspace());
    recorder.record(member.drainEvents());
    return Either.right(null);
  }
}
