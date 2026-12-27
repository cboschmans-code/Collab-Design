package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.MessageRecord;
import com.schippernaasttilde.collab.messaging.domain.model.Message;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class MessageRecordMapper {

  private MessageRecordMapper() {}

  static MessageRecord toRecord(Message message) {
    var state = message.state();
    return new MessageRecord(
        state.id(),
        state.workspaceId(),
        state.channelId(),
        state.threadRootId(),
        state.authorId(),
        state.clientId(),
        state.text(),
        state.mentions(),
        state.mentionsEveryone(),
        state.assetIds(),
        state.editedAt(),
        state.deletedAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  static Message toDomain(MessageRecord stored) {
    return Message.restore(
        new Message.State(
            stored.id(),
            stored.workspaceId(),
            stored.channelId(),
            stored.threadRootId(),
            stored.authorId(),
            stored.clientId(),
            stored.text(),
            stored.mentions(),
            stored.mentionsEveryone(),
            stored.assetIds(),
            stored.editedAt(),
            stored.deletedAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }
}
