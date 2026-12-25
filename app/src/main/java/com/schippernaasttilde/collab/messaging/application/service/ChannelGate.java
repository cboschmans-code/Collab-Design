package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import io.vavr.control.Either;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Finds a channel or message for someone, together with what they may do there. */
@Service
public class ChannelGate {

  /**
   * @param member null when the caller is not in the channel
   */
  public record Access(Channel channel, WorkspaceRole role, ChannelMember member) {

    boolean canRead() {
      return ChannelAccessPolicy.canRead(channel, role, member);
    }

    boolean canManage() {
      return ChannelAccessPolicy.canManage(channel, role, member);
    }
  }

  /** A message in a channel that the caller can read. */
  public record MessageAccess(Message message, Access access) {}

  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final MessageRepository messages;
  private final WorkspaceMembership workspaces;

  public ChannelGate(
      ChannelRepository channels,
      ChannelMemberRepository members,
      MessageRepository messages,
      WorkspaceMembership workspaces) {
    this.channels = channels;
    this.members = members;
    this.messages = messages;
    this.workspaces = workspaces;
  }

  /** Empty when there is no such channel, or the user is not in its workspace. */
  Optional<Access> find(UUID userId, UUID channelId) {
    return channels.findById(new ChannelId(channelId)).flatMap(it -> access(userId, it));
  }

  Either<MessagingError, Access> readable(UUID userId, UUID channelId) {
    return orNotFound(find(userId, channelId).filter(Access::canRead), channelId);
  }

  /** Also when the caller cannot read it: an admin can manage channels they are not in. */
  Either<MessagingError, Access> lockForChange(UUID userId, UUID channelId) {
    return orNotFound(
        channels.findAndLock(new ChannelId(channelId)).flatMap(it -> access(userId, it)),
        channelId);
  }

  Either<MessagingError, MessageAccess> readableMessage(UUID userId, UUID messageId) {
    var id = new MessageId(messageId);
    return messages
        .findById(id)
        .flatMap(message ->
            find(userId, message.channelId().value())
                .filter(Access::canRead)
                .map(it -> new MessageAccess(message, it)))
        .<Either<MessagingError, MessageAccess>>map(Either::right)
        .orElseGet(() -> Either.left(new MessageNotFound(id)));
  }

  private Optional<Access> access(UUID userId, Channel channel) {
    var user = new UserId(userId);
    return workspaces
        .roleOf(user, channel.workspaceId())
        .map(role -> new Access(channel, role, members.find(channel.id(), user).orElse(null)));
  }

  private static Either<MessagingError, Access> orNotFound(Optional<Access> found, UUID id) {
    return found
        .<Either<MessagingError, Access>>map(Either::right)
        .orElseGet(() -> Either.left(new ChannelNotFound(new ChannelId(id))));
  }
}
