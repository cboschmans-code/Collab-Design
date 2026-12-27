package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The table of who is in which channel. */
public interface ChannelMemberRecords {

  Optional<ChannelMemberRecord> find(UUID channelId, UUID userId);

  List<ChannelMemberRecord> findAll(UUID channelId);

  boolean hasOwner(UUID channelId);

  boolean isOnlyOwner(UUID channelId, UUID userId);

  /** Skips those who are in it already, and returns the others. They start with everything read. */
  List<UUID> add(
      UUID channelId, UUID workspaceId, Collection<UUID> users, ChannelView.Role role, Instant now);

  void changeRole(UUID channelId, UUID userId, ChannelView.Role role);

  void mute(UUID channelId, UUID userId, boolean muted);

  void remove(UUID channelId, UUID userId);

  /**
   * Leaves what they joined after {@code before}: then they came back.
   *
   * @return the channels they are no longer in
   */
  List<UUID> removeFromWorkspace(UUID userId, UUID workspaceId, Instant before);

  /** Only ever moves forward. */
  void markRead(UUID channelId, UUID userId, UUID lastRead);
}
