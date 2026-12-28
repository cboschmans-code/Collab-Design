package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.NameTaken;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import io.vavr.control.Either;

/** Names are unique in a workspace. */
public class ChannelNames {

  private final ChannelRepository channels;

  public ChannelNames(ChannelRepository channels) {
    this.channels = channels;
  }

  Either<MessagingError, Channel> requireFree(Channel channel) {
    var name = channel.name().orElseThrow();
    return channels.isNameTaken(channel.workspaceId(), name)
        ? Either.left(new NameTaken(name))
        : Either.right(channel);
  }
}
