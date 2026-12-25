package com.schippernaasttilde.collab.messaging.domain.service;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;

/**
 * Who may do what in a channel. The caller belongs to the workspace, with this role; {@code member}
 * is null when they are not in the channel. The workspace owner's right to read everything is for
 * compliance exports, so it does not count here.
 */
public final class ChannelAccessPolicy {

  private ChannelAccessPolicy() {}

  public static boolean canRead(Channel channel, WorkspaceRole role, ChannelMember member) {
    return member != null || isOpen(channel) && role != WorkspaceRole.GUEST;
  }

  public static boolean canPost(Channel channel, WorkspaceRole role, ChannelMember member) {
    return canRead(channel, role, member) && !channel.isArchived();
  }

  /** Rename, archive, remove people and change their roles. */
  public static boolean canManage(Channel channel, WorkspaceRole role, ChannelMember member) {
    return isOwner(member) || role.isAdmin() && (!channel.isDm() || member != null);
  }

  /**
   * An admin gets into a private channel only when nobody is left to let people in: otherwise they
   * could read every private channel.
   */
  public static boolean canAddOthers(
      Channel channel, WorkspaceRole role, ChannelMember member, boolean hasOwner) {
    return isOwner(member) || role.isAdmin() && (isOpen(channel) || !channel.isDm() && !hasOwner);
  }

  public static boolean canJoin(Channel channel, WorkspaceRole role) {
    return isOpen(channel) && role != WorkspaceRole.GUEST;
  }

  private static boolean isOpen(Channel channel) {
    return channel.visibility() == Visibility.PUBLIC;
  }

  private static boolean isOwner(ChannelMember member) {
    return member != null && member.isOwner();
  }
}
