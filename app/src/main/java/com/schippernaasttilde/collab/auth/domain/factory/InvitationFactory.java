package com.schippernaasttilde.collab.auth.domain.factory;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.InvitationPolicy;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new invitation its id and time, and the time to live of the settings. */
@Factory
public class InvitationFactory {

  private final InvitationPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public InvitationFactory(InvitationPolicy policy, IdGenerator ids, Clock clock) {
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  public Invitation send(WorkspaceId workspaceId, EmailAddress email, Role role, UserId invitedBy) {
    return Invitation.send(
        new InvitationId(ids.next()),
        workspaceId,
        email,
        role,
        invitedBy,
        policy.timeToLive(),
        clock.instant());
  }
}
