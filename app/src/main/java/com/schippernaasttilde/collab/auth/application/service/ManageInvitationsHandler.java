package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ManageInvitations;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

public class ManageInvitationsHandler implements ManageInvitations {

  private final InvitationRepository invitations;
  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final UserRepository users;
  private final WorkspaceAccess access;
  private final WorkspaceQueries queries;
  private final WorkspaceEventRecorder recorder;
  private final InvitationPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageInvitationsHandler(
      InvitationRepository invitations,
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      UserRepository users,
      WorkspaceAccess access,
      WorkspaceQueries queries,
      WorkspaceEventRecorder recorder,
      InvitationPolicy policy,
      IdGenerator ids,
      Clock clock) {
    this.invitations = invitations;
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.users = users;
    this.access = access;
    this.queries = queries;
    this.recorder = recorder;
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Invited> invite(
      UUID actorId, UUID workspaceId, List<String> emails, WorkspaceRole role) {
    var newRole = Roles.toDomain(role);
    return access
        .manager(actorId, workspaceId)
        .flatMap(it -> RolePolicy.mayGrantOrRemove(it.role(), newRole))
        .flatMap(ok -> validate(emails))
        .map(valid -> inviteAll(new UserId(actorId), new WorkspaceId(workspaceId), valid, newRole))
        .mapLeft(AuthFailures::of);
  }

  private static Either<AuthError, Collection<EmailAddress>> validate(List<String> emails) {
    var valid = new LinkedHashSet<EmailAddress>();
    var errors = new ArrayList<InvalidInput>();
    for (int i = 0; i < emails.size(); i++) {
      EmailAddress.validateThenCreate(emails.get(i), i)
          .toEither()
          .peek(valid::add)
          .peekLeft(errors::add);
    }
    return errors.isEmpty() ? Either.right(valid) : Either.left(new InvalidRequest(errors));
  }

  private Invited inviteAll(
      UserId actor, WorkspaceId workspaceId, Collection<EmailAddress> emails, Role role) {
    var added = new ArrayList<String>();
    var invited = new ArrayList<String>();
    for (var email : emails) {
      var user = users.findByEmail(email).filter(User::isActive).filter(User::isEmailVerified);
      if (user.isPresent()) {
        join(new MembershipId(workspaceId, user.get().id()), role, actor, actor);
        added.add(email.value());
      } else {
        send(workspaceId, email, role, actor);
        invited.add(email.value());
      }
    }
    return new Invited(added, invited);
  }

  private void send(WorkspaceId workspaceId, EmailAddress email, Role role, UserId actor) {
    var now = clock.instant();
    var open = invitations.findOpen(workspaceId, email);
    open.ifPresent(it -> it.renew(role, actor, policy.timeToLive(), now));
    save(
        open.orElseGet(() ->
            Invitation.send(
                new InvitationId(ids.next()),
                workspaceId,
                email,
                role,
                actor,
                policy.timeToLive(),
                now)));
  }

  /** Someone who is a member already keeps their role. */
  private void join(MembershipId id, Role role, UserId invitedBy, UserId actor) {
    if (memberships.findById(id).isEmpty()) {
      var membership = Membership.join(id, role, invitedBy, actor, clock.instant());
      memberships.save(membership);
      recorder.record(membership.drainEvents());
    }
  }

  @Override
  public Either<AuthFailure, List<InvitationView>> list(UUID actorId, UUID workspaceId) {
    return access
        .manager(actorId, workspaceId)
        .map(it -> queries.pendingInvitations(workspaceId, clock.instant()))
        .mapLeft(AuthFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> revoke(UUID actorId, UUID workspaceId, UUID invitationId) {
    return access
        .manager(actorId, workspaceId)
        .flatMap(it ->
            invitations
                .findById(new InvitationId(invitationId))
                .filter(found -> found.workspaceId().equals(it.workspace().id()))
                .<Either<AuthError, Invitation>>map(Either::right)
                .orElseGet(() -> Either.left(new NotFound())))
        .<Void>flatMap(invitation ->
            invitation
                .revoke(new UserId(actorId), clock.instant())
                .flatMap(ok -> {
                  save(invitation);
                  return Either.right(null);
                }))
        .mapLeft(AuthFailures::of);
  }

  /**
   * Part of a sign-in, and of its transaction. Skips what cannot be accepted anymore, so an old
   * invitation never stops anyone from signing in.
   */
  void acceptPendingFor(User user) {
    if (!user.isEmailVerified()) {
      return;
    }
    for (var invitation : invitations.findOpen(user.email())) {
      var workspaceExists =
          workspaces.findById(invitation.workspaceId()).filter(it -> !it.isDeleted()).isPresent();
      if (workspaceExists
          && invitation.accept(user.id(), user.email(), clock.instant()).isRight()) {
        save(invitation);
        join(
            new MembershipId(invitation.workspaceId(), user.id()),
            invitation.role(),
            invitation.invitedBy(),
            user.id());
      }
    }
  }

  private void save(Invitation invitation) {
    invitations.save(invitation);
    recorder.record(invitation.drainEvents());
  }
}
