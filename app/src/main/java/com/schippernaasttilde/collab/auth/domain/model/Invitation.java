package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.shared.domain.DomainEvents;
import io.vavr.control.Either;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** For someone who has not signed in yet, or whose email address is not verified. */
@AggregateRoot
public final class Invitation extends DomainEvents<WorkspaceEvent> {

  /** Plain values, for storing an invitation and reading it back. */
  public record State(
      UUID id,
      UUID workspaceId,
      String email,
      Role role,
      UUID invitedBy,
      Instant expiresAt,
      Instant acceptedAt,
      Instant revokedAt,
      Instant createdAt,
      Instant updatedAt) {}

  @Identity private final InvitationId id;
  private final WorkspaceId workspaceId;
  private final EmailAddress email;
  private Role role;
  private UserId invitedBy;
  private Instant expiresAt;
  private Instant acceptedAt;
  private Instant revokedAt;
  private final Instant createdAt;
  private Instant updatedAt;

  private Invitation(State state) {
    id = new InvitationId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    email = new EmailAddress(state.email());
    role = state.role();
    invitedBy = new UserId(state.invitedBy());
    expiresAt = state.expiresAt();
    acceptedAt = state.acceptedAt();
    revokedAt = state.revokedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
  }

  public static Invitation send(
      InvitationId id,
      WorkspaceId workspaceId,
      EmailAddress email,
      Role role,
      UserId invitedBy,
      Duration timeToLive,
      Instant now) {
    var invitation =
        new Invitation(
            new State(
                id.value(),
                workspaceId.value(),
                email.value(),
                role,
                invitedBy.value(),
                now.plus(timeToLive),
                null,
                null,
                now,
                now));
    invitation.registerSent();
    return invitation;
  }

  /** Reads back what {@link #state()} returned. */
  public static Invitation restore(State state) {
    return new Invitation(state);
  }

  /** Inviting someone again, also after the first invitation expired. */
  public void renew(Role newRole, UserId newInvitedBy, Duration timeToLive, Instant now) {
    role = newRole;
    invitedBy = newInvitedBy;
    expiresAt = now.plus(timeToLive);
    updatedAt = now;
    registerSent();
  }

  private void registerSent() {
    registerEvent(new WorkspaceEvent.InvitationSent(workspaceId, id, email, role, invitedBy));
  }

  public Either<AuthError, Void> revoke(UserId actor, Instant now) {
    if (!isPending(now)) {
      return Either.left(new NotFound());
    }
    revokedAt = now;
    updatedAt = now;
    registerEvent(new WorkspaceEvent.InvitationRevoked(workspaceId, id, email, actor));
    return Either.right(null);
  }

  /** Works once, before it expires, for the user with this email address. */
  public Either<AuthError, Void> accept(UserId user, EmailAddress userEmail, Instant now) {
    if (!isPending(now) || !email.equals(userEmail)) {
      return Either.left(new NotFound());
    }
    acceptedAt = now;
    updatedAt = now;
    registerEvent(new WorkspaceEvent.InvitationAccepted(workspaceId, id, email, user));
    return Either.right(null);
  }

  private boolean isPending(Instant now) {
    return acceptedAt == null && revokedAt == null && now.isBefore(expiresAt);
  }

  public InvitationId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public Role role() {
    return role;
  }

  public UserId invitedBy() {
    return invitedBy;
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        email.value(),
        role,
        invitedBy.value(),
        expiresAt,
        acceptedAt,
        revokedAt,
        createdAt,
        updatedAt);
  }
}
