package com.schippernaasttilde.collab.messaging.application.view;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param dmUserIds everyone in a DM; empty for channels
 * @param membership null when the caller is not in the channel
 */
public record ChannelView(
    UUID id,
    UUID workspaceId,
    boolean dm,
    String name,
    String topic,
    ChannelVisibility visibility,
    boolean archived,
    int memberCount,
    Instant lastMessageAt,
    List<UUID> dmUserIds,
    Membership membership) {

  public enum Role {
    OWNER,
    MEMBER
  }

  /** The counts stop at 99. */
  public record Membership(
      Role role, boolean muted, UUID lastReadMessageId, int unreadCount, int mentionCount) {}
}
