package com.schippernaasttilde.collab.messaging.domain.error;

import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelName;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What can go wrong as expected. Never holds message text, because errors may be logged. */
public sealed interface MessagingError {

  sealed interface InvalidInput extends MessagingError {
    record InvalidChannelName() implements InvalidInput {}

    record InvalidTopic() implements InvalidInput {}

    record InvalidText(int length, int maxLength) implements InvalidInput {}

    record InvalidEmoji() implements InvalidInput {}

    record InvalidDmMembers(int count, int max) implements InvalidInput {}
  }

  /** Every invalid field of one request. */
  record InvalidRequest(List<InvalidInput> errors) implements MessagingError {}

  record NotPermitted() implements MessagingError {}

  /** Also when the caller is not a member. */
  record WorkspaceNotFound() implements MessagingError {}

  sealed interface ChannelError extends MessagingError {
    /** Also when it exists but the caller may not see it. */
    record ChannelNotFound(ChannelId id) implements ChannelError {}

    record MemberNotFound() implements ChannelError {}

    record NameTaken(ChannelName name) implements ChannelError {}

    record Archived(ChannelId id) implements ChannelError {}

    record DmNotEditable(ChannelId id) implements ChannelError {}

    record LastChannelOwner(ChannelId id) implements ChannelError {}
  }

  sealed interface MessageError extends MessagingError {
    /** Also when it exists but the caller may not see it. */
    record MessageNotFound(MessageId id) implements MessageError {}

    record AlreadyDeleted(MessageId id) implements MessageError {}

    record EditWindowClosed(MessageId id) implements MessageError {}

    record ReplyToReply(MessageId id) implements MessageError {}

    record AttachmentNotAllowed(Set<UUID> assetIds) implements MessageError {}
  }
}
