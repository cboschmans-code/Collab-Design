package com.schippernaasttilde.collab.messaging.domain.model;

import org.jmolecules.ddd.annotation.ValueObject;

/** Someone's place in a channel. How far they have read is only changed in the database. */
@ValueObject
public record ChannelMember(UserId userId, ChannelRole role, boolean muted) {

  public boolean isOwner() {
    return role == ChannelRole.OWNER;
  }
}
