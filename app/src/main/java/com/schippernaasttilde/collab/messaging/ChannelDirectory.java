package com.schippernaasttilde.collab.messaging;

import java.util.Optional;
import java.util.UUID;

/** Names of channels, without an access check: only for what is shown to people who have access. */
public interface ChannelDirectory {

  /**
   * @param name null for a DM
   */
  record ChannelName(UUID workspaceId, String name, boolean dm) {}

  Optional<ChannelName> find(UUID channelId);
}
