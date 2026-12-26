package com.schippernaasttilde.collab.messaging.domain.service;

import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Who hears about a new message. Only ever members of the channel, and never its author. */
public final class NotificationAudiencePolicy {

  private NotificationAudiencePolicy() {}

  /**
   * Who muted the channel only hears of it when they are mentioned by name.
   *
   * @param threadParticipants empty when the message is not a reply
   */
  public static List<UserId> audience(
      Message message,
      boolean dm,
      Collection<ChannelMember> members,
      Set<UserId> threadParticipants) {
    var mentions = message.mentions();
    return members.stream()
        .filter(it -> !it.userId().equals(message.authorId()))
        .filter(it ->
            mentions.users().contains(it.userId())
                || !it.muted()
                    && (mentions.everyone() || dm || threadParticipants.contains(it.userId())))
        .map(ChannelMember::userId)
        .toList();
  }
}
