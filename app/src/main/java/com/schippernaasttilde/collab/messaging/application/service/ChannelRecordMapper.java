package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecord;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelKind;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class ChannelRecordMapper {

  private ChannelRecordMapper() {}

  static ChannelRecord toRecord(Channel channel) {
    var state = channel.state();
    return new ChannelRecord(
        state.id(),
        state.workspaceId(),
        state.kind().name(),
        state.name(),
        state.topic(),
        ChannelVisibility.valueOf(state.visibility().name()),
        state.dmKey(),
        state.createdBy(),
        state.archivedAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  static Channel toDomain(ChannelRecord stored) {
    return Channel.restore(
        new Channel.State(
            stored.id(),
            stored.workspaceId(),
            ChannelKind.valueOf(stored.kind()),
            stored.name(),
            stored.topic(),
            Visibility.valueOf(stored.visibility().name()),
            stored.dmKey(),
            stored.createdBy(),
            stored.archivedAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }
}
