package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.service.WorkspaceAccess.Access;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.auth.domain.service.OwnershipPolicy;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.UUID;

/** What changing and removing a member have in common. */
public class MemberChanges {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceEventRecorder recorder;
  private final Clock clock;

  public MemberChanges(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceEventRecorder recorder,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.recorder = recorder;
    this.clock = clock;
  }

  Either<AuthError, Membership> find(Access it, UUID userId) {
    return memberships
        .findById(new MembershipId(it.workspace().id(), new UserId(userId)))
        .<Either<AuthError, Membership>>map(Either::right)
        .orElseGet(() -> Either.left(new NotFound()));
  }

  Either<AuthError, Void> keepAnOwner(Access it, Membership member) {
    return OwnershipPolicy.mayLose(member.role(), memberships.countOwners(it.workspace().id()));
  }

  /** The membership itself is saved already. */
  Either<AuthError, Void> finish(Access it, Membership member) {
    it.workspace().membersChanged(clock.instant());
    workspaces.save(it.workspace());
    recorder.record(member.drainEvents());
    return Either.right(null);
  }
}
