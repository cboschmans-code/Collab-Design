package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.InviteMembersUseCase;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.factory.InvitationFactory;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.InvitationPolicy;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

public class InviteMembersHandler implements InviteMembersUseCase {

  private final InvitationRepository invitations;
  private final UserRepository users;
  private final WorkspaceAccess access;
  private final InvitationChanges changes;
  private final InvitationPolicy policy;
  private final InvitationFactory factory;
  private final Clock clock;

  public InviteMembersHandler(
      InvitationRepository invitations,
      UserRepository users,
      WorkspaceAccess access,
      InvitationChanges changes,
      InvitationPolicy policy,
      InvitationFactory factory,
      Clock clock) {
    this.invitations = invitations;
    this.users = users;
    this.access = access;
    this.changes = changes;
    this.policy = policy;
    this.factory = factory;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Invited> handle(InviteMembers command) {
    var newRole = Roles.toDomain(command.role());
    return access
        .manager(command.actorId(), command.workspaceId())
        .flatMap(it -> RolePolicy.mayGrantOrRemove(it.role(), newRole))
        .flatMap(ok -> validate(command.emails()))
        .map(valid ->
            inviteAll(
                new UserId(command.actorId()),
                new WorkspaceId(command.workspaceId()),
                valid,
                newRole))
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
        changes.join(new MembershipId(workspaceId, user.get().id()), role, actor, actor);
        added.add(email.value());
      } else {
        send(workspaceId, email, role, actor);
        invited.add(email.value());
      }
    }
    return new Invited(added, invited);
  }

  private void send(WorkspaceId workspaceId, EmailAddress email, Role role, UserId actor) {
    var open = invitations.findOpen(workspaceId, email);
    open.ifPresent(it -> it.renew(role, actor, policy.timeToLive(), clock.instant()));
    changes.save(open.orElseGet(() -> factory.send(workspaceId, email, role, actor)));
  }
}
