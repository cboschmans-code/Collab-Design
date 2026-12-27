package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError;
import java.util.List;

/** From the errors of the domain to those of the use cases. No default, so none is forgotten. */
final class MessagingFailures {

  private MessagingFailures() {}

  static MessagingFailure of(MessagingError error) {
    return switch (error) {
      case MessagingError.InvalidRequest it ->
          new MessagingFailure.InvalidRequest(
              it.errors().stream().map(MessagingFailures::field).toList());
      case InvalidInput it -> new MessagingFailure.InvalidRequest(List.of(field(it)));
      case MessagingError.NotPermitted it -> new MessagingFailure.NotPermitted();
      case MessagingError.WorkspaceNotFound it -> new MessagingFailure.WorkspaceNotFound();
      case ChannelError.ChannelNotFound it -> new MessagingFailure.ChannelNotFound();
      case ChannelError.MemberNotFound it -> new MessagingFailure.MemberNotFound();
      case ChannelError.NameTaken it -> new MessagingFailure.NameTaken();
      case ChannelError.Archived it -> new MessagingFailure.Archived();
      case ChannelError.DmNotEditable it -> new MessagingFailure.DmNotEditable();
      case ChannelError.LastChannelOwner it -> new MessagingFailure.LastChannelOwner();
      case MessageError.MessageNotFound it -> new MessagingFailure.MessageNotFound();
      case MessageError.AlreadyDeleted it -> new MessagingFailure.AlreadyDeleted();
      case MessageError.EditWindowClosed it -> new MessagingFailure.EditWindowClosed();
      case MessageError.ReplyToReply it -> new MessagingFailure.ReplyToReply();
      case MessageError.AttachmentNotAllowed it ->
          new MessagingFailure.AttachmentNotAllowed(it.assetIds());
    };
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidInput.InvalidChannelName it -> InvalidField.CHANNEL_NAME;
      case InvalidInput.InvalidTopic it -> InvalidField.TOPIC;
      case InvalidInput.InvalidText it -> InvalidField.TEXT;
      case InvalidInput.InvalidEmoji it -> InvalidField.EMOJI;
      case InvalidInput.InvalidDmMembers it -> InvalidField.DM_MEMBERS;
    };
  }
}
