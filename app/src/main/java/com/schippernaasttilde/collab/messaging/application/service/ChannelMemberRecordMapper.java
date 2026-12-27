package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelMemberRecord;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class ChannelMemberRecordMapper {

  private ChannelMemberRecordMapper() {}

  static ChannelMember toDomain(ChannelMemberRecord stored) {
    return new ChannelMember(new UserId(stored.userId()), toDomain(stored.role()), stored.muted());
  }

  static ChannelRole toDomain(ChannelView.Role role) {
    return ChannelRole.valueOf(role.name());
  }

  static ChannelView.Role toRecord(ChannelRole role) {
    return ChannelView.Role.valueOf(role.name());
  }
}
