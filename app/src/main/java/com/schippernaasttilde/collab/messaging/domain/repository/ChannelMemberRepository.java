package com.schippernaasttilde.collab.messaging.domain.repository;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChannelMemberRepository {

  Optional<ChannelMember> find(ChannelId channelId, UserId userId);

  List<ChannelMember> findAll(ChannelId channelId);

  boolean hasOwner(ChannelId channelId);

  boolean isOnlyOwner(ChannelId channelId, UserId userId);

  /** Skips those who are in it already, and returns the others. They start with everything read. */
  List<UserId> add(Channel channel, Collection<UserId> users, ChannelRole role, Instant now);

  void changeRole(ChannelId channelId, UserId userId, ChannelRole role);

  void mute(ChannelId channelId, UserId userId, boolean muted);

  void remove(ChannelId channelId, UserId userId);

  /**
   * Leaves what they joined after {@code before}: then they came back.
   *
   * @return the channels they are no longer in
   */
  List<ChannelId> removeFromWorkspace(UserId userId, WorkspaceId workspaceId, Instant before);

  /** Only ever moves forward. */
  void markRead(ChannelId channelId, UserId userId, MessageId lastRead);
}
