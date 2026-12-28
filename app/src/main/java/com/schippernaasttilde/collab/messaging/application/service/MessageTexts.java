package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.service.BroadcastMentionPolicy;
import com.schippernaasttilde.collab.messaging.domain.service.MentionParser;
import io.vavr.control.Either;
import java.util.LinkedHashSet;
import java.util.List;

/** What sending and editing a message share: its text, and who it mentions. */
public class MessageTexts {

  private final ChatPolicy policy;
  private final BroadcastMentionPolicy broadcasts;

  public MessageTexts(ChatPolicy policy, BroadcastMentionPolicy broadcasts) {
    this.policy = policy;
    this.broadcasts = broadcasts;
  }

  Either<MessagingError, MessageText> text(String raw, boolean withFiles) {
    return MessageText.validateThenCreate(raw, withFiles, policy.maxTextLength())
        .toEither()
        .mapLeft(error -> error);
  }

  /** Keeps only members of the channel, and @here and @channel only from who may use them. */
  Mentions mentions(MessageText text, ChannelGate.Access access, List<ChannelMember> everyone) {
    var found = MentionParser.parse(text);
    var users = new LinkedHashSet<>(found.users());
    users.retainAll(
        everyone.stream().map(ChannelMember::userId).collect(java.util.stream.Collectors.toSet()));
    var owner = access.member() != null && access.member().isOwner();
    return new Mentions(
        users,
        found.everyone() && broadcasts.mayAddressEveryone(everyone.size(), owner, access.role()));
  }
}
