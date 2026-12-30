package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import java.time.Clock;

/** The invitations that wait for someone to sign in. */
public class PendingInvitations {

  private final InvitationRepository invitations;
  private final WorkspaceRepository workspaces;
  private final InvitationChanges changes;
  private final Clock clock;

  public PendingInvitations(
      InvitationRepository invitations,
      WorkspaceRepository workspaces,
      InvitationChanges changes,
      Clock clock) {
    this.invitations = invitations;
    this.workspaces = workspaces;
    this.changes = changes;
    this.clock = clock;
  }

  /**
   * Part of a sign-in, and of its transaction. Skips what cannot be accepted anymore, so an old
   * invitation never stops anyone from signing in.
   */
  void acceptFor(User user) {
    if (!user.isEmailVerified()) {
      return;
    }
    for (var invitation : invitations.findOpen(user.email())) {
      var workspaceExists =
          workspaces.findById(invitation.workspaceId()).filter(it -> !it.isDeleted()).isPresent();
      if (workspaceExists
          && invitation.accept(user.id(), user.email(), clock.instant()).isRight()) {
        changes.save(invitation);
        changes.join(
            new MembershipId(invitation.workspaceId(), user.id()),
            invitation.role(),
            invitation.invitedBy(),
            user.id());
      }
    }
  }
}
