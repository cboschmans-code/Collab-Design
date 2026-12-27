package com.schippernaasttilde.collab.messaging.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The table of channels and DMs. */
public interface ChannelRecords {

  Optional<ChannelRecord> findById(UUID id);

  /** Until the transaction ends, others who call this for the same channel wait. */
  Optional<ChannelRecord> findAndLock(UUID id);

  /** Waits for anyone who is creating the same DM right now. */
  Optional<ChannelRecord> findDm(UUID workspaceId, String key);

  boolean isNameTaken(UUID workspaceId, String name);

  /** Writes at once, because rows of other tables refer to it. */
  void save(ChannelRecord channel);

  void recordMessage(UUID id, Instant sentAt);
}
