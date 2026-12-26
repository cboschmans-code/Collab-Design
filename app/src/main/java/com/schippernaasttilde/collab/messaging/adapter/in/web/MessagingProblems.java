package com.schippernaasttilde.collab.messaging.adapter.in.web;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.Archived;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.DmNotEditable;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.LastChannelOwner;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.NameTaken;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidChannelName;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidDmMembers;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidEmoji;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidText;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidTopic;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AttachmentNotAllowed;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.EditWindowClosed;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.ReplyToReply;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.WorkspaceNotFound;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
public final class MessagingProblems {

  record InvalidField(String field, String code) {}

  private MessagingProblems() {}

  public static String code(MessagingError error) {
    return String.valueOf(of(error).getProperties().get("code"));
  }

  static ErrorResponseException exception(MessagingError error) {
    var problem = of(error);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(MessagingError error) {
    return switch (error) {
      case InvalidRequest it -> invalid(it.errors());
      case InvalidInput it -> invalid(List.of(it));
      case NotPermitted it -> Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED");
      case WorkspaceNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "WORKSPACE_NOT_FOUND");
      case ChannelNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "CHANNEL_NOT_FOUND");
      case MemberNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND");
      case NameTaken it -> Problems.of(HttpStatus.CONFLICT, "CHANNEL_NAME_TAKEN");
      case Archived it -> Problems.of(HttpStatus.CONFLICT, "CHANNEL_ARCHIVED");
      case DmNotEditable it -> Problems.of(HttpStatus.CONFLICT, "DM_NOT_EDITABLE");
      case LastChannelOwner it -> Problems.of(HttpStatus.CONFLICT, "LAST_CHANNEL_OWNER");
      case MessageNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND");
      case AlreadyDeleted it -> Problems.of(HttpStatus.CONFLICT, "MESSAGE_DELETED");
      case EditWindowClosed it -> Problems.of(HttpStatus.CONFLICT, "EDIT_WINDOW_CLOSED");
      case ReplyToReply it -> Problems.of(HttpStatus.CONFLICT, "REPLY_TO_REPLY");
      case AttachmentNotAllowed it -> notAttachable(it);
    };
  }

  private static ProblemDetail notAttachable(AttachmentNotAllowed error) {
    var problem = Problems.of(HttpStatus.CONFLICT, "ATTACHMENT_NOT_ALLOWED");
    problem.setProperty("assetIds", error.assetIds());
    return problem;
  }

  private static ProblemDetail invalid(List<InvalidInput> errors) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", errors.stream().map(MessagingProblems::field).toList());
    return problem;
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidChannelName it -> new InvalidField("name", "INVALID_CHANNEL_NAME");
      case InvalidTopic it -> new InvalidField("topic", "INVALID_TOPIC");
      case InvalidText it -> new InvalidField("text", "INVALID_TEXT");
      case InvalidEmoji it -> new InvalidField("emoji", "INVALID_EMOJI");
      case InvalidDmMembers it -> new InvalidField("userIds", "INVALID_DM_MEMBERS");
    };
  }
}
