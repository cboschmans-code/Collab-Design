package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import java.time.Clock;

/** Saves invitations and who joins through them, and tells what happened. */
public class InvitationChanges {

  private final InvitationRepository invitations;
  private final MembershipRepository memberships;
  private final WorkspaceEventRecorder recorder;
  private final Clock clock;

  public InvitationChanges(
      InvitationRepository invitations,
      MembershipRepository memberships,
      WorkspaceEventRecorder recorder,
      Clock clock) {
    this.invitations = invitations;
    this.memberships = memberships;
    this.recorder = recorder;
    this.clock = clock;
  }

  /** Someone who is a member already keeps their role. */
  void join(MembershipId id, Role role, UserId invitedBy, UserId actor) {
    if (memberships.findById(id).isEmpty()) {
      var membership = Membership.join(id, role, invitedBy, actor, clock.instant());
      memberships.save(membership);
      recorder.record(membership.drainEvents());
    }
  }

  void save(Invitation invitation) {
    invitations.save(invitation);
    recorder.record(invitation.drainEvents());
  }
}
