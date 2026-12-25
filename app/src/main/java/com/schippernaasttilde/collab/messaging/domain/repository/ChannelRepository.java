package com.schippernaasttilde.collab.messaging.domain.repository;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelName;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import java.time.Instant;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface ChannelRepository {

  Optional<Channel> findById(ChannelId id);

  /** Until the transaction ends, others who call this for the same channel wait. */
  Optional<Channel> findAndLock(ChannelId id);

  /** Waits for anyone who is creating the same DM right now. */
  Optional<Channel> findDm(WorkspaceId workspaceId, DmKey key);

  boolean isNameTaken(WorkspaceId workspaceId, ChannelName name);

  void save(Channel channel);

  void recordMessage(ChannelId id, Instant sentAt);
}
