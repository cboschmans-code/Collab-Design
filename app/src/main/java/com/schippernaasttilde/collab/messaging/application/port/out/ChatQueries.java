package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.ChannelDirectory.ChannelName;
import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Everything as {@code viewer} sees it. The access has been checked, except where it says so. */
public interface ChatQueries {

  List<ChannelView> joinedChannels(UUID viewer, UUID workspaceId);

  /** Public channels that are not archived. */
  List<ChannelView> joinableChannels(UUID viewer, UUID workspaceId);

  ChannelView channel(UUID viewer, UUID channelId);

  Set<UUID> channelIds(UUID viewer, UUID workspaceId, boolean includePublic);

  Set<UUID> joinedChannelIds(UUID viewer, Collection<UUID> workspaceIds);

  /** Without an access check. */
  Optional<ChannelName> nameOf(UUID channelId);

  /** Whether each of them is in some channel, not a DM, with {@code viewer}. */
  boolean shareChannels(UUID viewer, UUID workspaceId, Set<UUID> others);

  List<ChannelMemberView> members(UUID channelId, MemberPosition after, int limit);

  MessageView message(UUID viewer, UUID messageId);

  /** Newest first. Without a message: the newest. */
  List<MessageView> older(UUID viewer, UUID channelId, UUID than, boolean inclusive, int limit);

  /** Oldest first. */
  List<MessageView> newer(UUID viewer, UUID channelId, UUID than, int limit);

  /** Oldest first. */
  List<MessageView> replies(UUID viewer, UUID rootId, UUID after, int limit);
}
