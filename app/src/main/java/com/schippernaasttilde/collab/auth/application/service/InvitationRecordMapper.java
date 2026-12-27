package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecord;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class InvitationRecordMapper {

  private InvitationRecordMapper() {}

  static InvitationRecord toRecord(Invitation invitation) {
    var state = invitation.state();
    return new InvitationRecord(
        state.id(),
        state.workspaceId(),
        state.email(),
        Roles.toApi(state.role()),
        state.invitedBy(),
        state.expiresAt(),
        state.acceptedAt(),
        state.revokedAt(),
        state.createdAt(),
        state.updatedAt());
  }

  static Invitation toDomain(InvitationRecord stored) {
    return Invitation.restore(
        new Invitation.State(
            stored.id(),
            stored.workspaceId(),
            stored.email(),
            Roles.toDomain(stored.role()),
            stored.invitedBy(),
            stored.expiresAt(),
            stored.acceptedAt(),
            stored.revokedAt(),
            stored.createdAt(),
            stored.updatedAt()));
  }
}
