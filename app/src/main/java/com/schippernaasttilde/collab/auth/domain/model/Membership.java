package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.shared.domain.DomainEvents;
import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/**
 * One user in one workspace. Apart from {@link Workspace}, so that a workspace with thousands of
 * members is never loaded whole. Who may change it is decided by RolePolicy and OwnershipPolicy.
 */
@AggregateRoot
public final class Membership extends DomainEvents<WorkspaceEvent> {

  /** Plain values, for storing a membership and reading it back. */
  public record State(UUID workspaceId, UUID userId, Role role, UUID invitedBy, Instant joinedAt) {}

  @Identity private final MembershipId id;
  private Role role;
  private final UUID invitedBy;
  private final Instant joinedAt;

  private Membership(State state) {
    id = new MembershipId(new WorkspaceId(state.workspaceId()), new UserId(state.userId()));
    role = state.role();
    invitedBy = state.invitedBy();
    joinedAt = state.joinedAt();
  }

  /**
   * @param invitedBy null for the creator of a workspace
   * @param actor whose action this is: the inviter, or the user who accepts an invitation
   */
  public static Membership join(
      MembershipId id, Role role, UserId invitedBy, UserId actor, Instant now) {
    var membership =
        new Membership(
            new State(
                id.workspaceId().value(),
                id.userId().value(),
                role,
                invitedBy == null ? null : invitedBy.value(),
                now));
    membership.registerEvent(
        new WorkspaceEvent.MemberJoined(id.workspaceId(), id.userId(), role, actor));
    return membership;
  }

  /** Reads back what {@link #state()} returned. */
  public static Membership restore(State state) {
    return new Membership(state);
  }

  public void changeRole(Role newRole, UserId actor) {
    if (newRole != role) {
      registerEvent(
          new WorkspaceEvent.MemberRoleChanged(
              id.workspaceId(), id.userId(), role, newRole, actor));
      role = newRole;
    }
  }

  public void leave(UserId actor) {
    registerEvent(new WorkspaceEvent.MemberLeft(id.workspaceId(), id.userId(), actor));
  }

  public MembershipId id() {
    return id;
  }

  public Role role() {
    return role;
  }

  public State state() {
    return new State(id.workspaceId().value(), id.userId().value(), role, invitedBy, joinedAt);
  }
}
