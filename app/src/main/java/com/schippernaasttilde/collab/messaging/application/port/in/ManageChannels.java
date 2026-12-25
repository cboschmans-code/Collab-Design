package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.UUID;

public interface ManageChannels {

  Either<MessagingError, ChannelView> create(CreateChannel command);

  /** Finds the DM of exactly these people, and creates it when needed. */
  Either<MessagingError, ChannelView> createOrGetDm(
      UUID userId, UUID workspaceId, Collection<UUID> others);

  Either<MessagingError, Void> update(UpdateChannel command);

  record CreateChannel(
      UUID userId,
      UUID workspaceId,
      String name,
      String topic,
      ChannelVisibility visibility,
      Collection<UUID> memberIds) {}

  /** Null leaves a value as it is. */
  record UpdateChannel(UUID userId, UUID channelId, String name, String topic, Boolean archived) {}
}
