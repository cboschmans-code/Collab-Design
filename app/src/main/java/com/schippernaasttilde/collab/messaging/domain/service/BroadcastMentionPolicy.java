package com.schippernaasttilde.collab.messaging.domain.service;

import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;

/**
 * Who may address everyone with @here or @channel.
 *
 * @param openUpTo in a channel with at most this many members, everybody may
 */
public record BroadcastMentionPolicy(int openUpTo) {

  public boolean mayAddressEveryone(int members, boolean channelOwner, WorkspaceRole role) {
    return members <= openUpTo || channelOwner || role.isAdmin();
  }
}
