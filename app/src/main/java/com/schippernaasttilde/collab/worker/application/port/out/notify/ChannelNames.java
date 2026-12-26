package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.util.Optional;
import java.util.UUID;

public interface ChannelNames {

  /**
   * @param name null for a DM
   */
  record Channel(String name, boolean dm) {}

  Optional<Channel> find(UUID channelId);
}
