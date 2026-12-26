package com.schippernaasttilde.collab.auth.domain.model;

import java.util.Optional;
import org.jmolecules.event.annotation.DomainEvent;

/** Everything that happens in a workspace. Each of these ends up in the audit log. */
@DomainEvent
public sealed interface WorkspaceEvent {

  WorkspaceId workspaceId();

  UserId actor();

  record Created(WorkspaceId workspaceId, WorkspaceName name, UserId actor)
      implements WorkspaceEvent {}

  record Renamed(WorkspaceId workspaceId, WorkspaceName from, WorkspaceName to, UserId actor)
      implements WorkspaceEvent {}

  record Deleted(WorkspaceId workspaceId, UserId actor) implements WorkspaceEvent {}

  record Restored(WorkspaceId workspaceId, UserId actor) implements WorkspaceEvent {}

  /** Without a reason when it was lifted. */
  record LegalHoldChanged(WorkspaceId workspaceId, Optional<String> reason, UserId actor)
      implements WorkspaceEvent {}

  record MemberJoined(WorkspaceId workspaceId, UserId userId, Role role, UserId actor)
      implements WorkspaceEvent {}

  record MemberLeft(WorkspaceId workspaceId, UserId userId, UserId actor)
      implements WorkspaceEvent {}

  record MemberRoleChanged(WorkspaceId workspaceId, UserId userId, Role from, Role to, UserId actor)
      implements WorkspaceEvent {}

  record InvitationSent(
      WorkspaceId workspaceId,
      InvitationId invitationId,
      EmailAddress email,
      Role role,
      UserId actor)
      implements WorkspaceEvent {}

  record InvitationRevoked(
      WorkspaceId workspaceId, InvitationId invitationId, EmailAddress email, UserId actor)
      implements WorkspaceEvent {}

  record InvitationAccepted(
      WorkspaceId workspaceId, InvitationId invitationId, EmailAddress email, UserId actor)
      implements WorkspaceEvent {}
}
