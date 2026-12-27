package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecord;
import com.schippernaasttilde.collab.auth.domain.model.Membership;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class MembershipRecordMapper {

  private MembershipRecordMapper() {}

  static MembershipRecord toRecord(Membership membership) {
    var state = membership.state();
    return new MembershipRecord(
        state.workspaceId(),
        state.userId(),
        Roles.toApi(state.role()),
        state.invitedBy(),
        state.joinedAt());
  }

  static Membership toDomain(MembershipRecord stored) {
    return Membership.restore(
        new Membership.State(
            stored.workspaceId(),
            stored.userId(),
            Roles.toDomain(stored.role()),
            stored.invitedBy(),
            stored.joinedAt()));
  }
}
