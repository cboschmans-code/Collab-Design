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

  /** Skips those who are in it already. The others start with everything read. */
  void add(Channel channel, Collection<UserId> users, ChannelRole role, Instant now);

  void changeRole(ChannelId channelId, UserId userId, ChannelRole role);

  void remove(ChannelId channelId, UserId userId);

  /** Leaves what they joined after {@code before}: then they came back. */
  void removeFromWorkspace(UserId userId, WorkspaceId workspaceId, Instant before);

  /** Only ever moves forward. */
  void markRead(ChannelId channelId, UserId userId, MessageId lastRead);
}
