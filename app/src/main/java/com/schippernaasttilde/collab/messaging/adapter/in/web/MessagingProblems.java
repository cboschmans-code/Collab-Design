package com.schippernaasttilde.collab.messaging.adapter.in.web;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.Archived;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.AttachmentNotAllowed;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.DmNotEditable;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.EditWindowClosed;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidRequest;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.LastChannelOwner;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.MemberNotFound;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.MessageNotFound;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.NameTaken;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.NotPermitted;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.ReplyToReply;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.WorkspaceNotFound;
import com.schippernaasttilde.collab.shared.web.Problems;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
public final class MessagingProblems {

  record InvalidField(String field, String code) {}

  private MessagingProblems() {}

  /** A command as the use cases take it, or the refusal that says what is wrong with it. */
  public static <T> Either<MessagingFailure, T> valid(
      Validation<Seq<MessagingFailure.InvalidField>, T> command) {
    return command.toEither().mapLeft(fields -> new InvalidRequest(fields.toJavaList()));
  }

  public static String code(MessagingFailure failure) {
    return String.valueOf(of(failure).getProperties().get("code"));
  }

  static ErrorResponseException exception(MessagingFailure failure) {
    var problem = of(failure);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(MessagingFailure failure) {
    return switch (failure) {
      case InvalidRequest it -> invalid(it.fields());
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

  private static ProblemDetail notAttachable(AttachmentNotAllowed failure) {
    var problem = Problems.of(HttpStatus.CONFLICT, "ATTACHMENT_NOT_ALLOWED");
    problem.setProperty("assetIds", failure.assetIds());
    return problem;
  }

  private static ProblemDetail invalid(List<MessagingFailure.InvalidField> fields) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", fields.stream().map(MessagingProblems::field).toList());
    return problem;
  }

  private static InvalidField field(MessagingFailure.InvalidField invalid) {
    return switch (invalid) {
      case CHANNEL_NAME -> new InvalidField("name", "INVALID_CHANNEL_NAME");
      case TOPIC -> new InvalidField("topic", "INVALID_TOPIC");
      case TEXT -> new InvalidField("text", "INVALID_TEXT");
      case EMOJI -> new InvalidField("emoji", "INVALID_EMOJI");
      case DM_MEMBERS -> new InvalidField("userIds", "INVALID_DM_MEMBERS");
      case MEMBER_IDS -> new InvalidField("memberIds", "INVALID_MEMBERS");
      case USER_IDS -> new InvalidField("userIds", "INVALID_MEMBERS");
      case CLIENT_ID -> new InvalidField("clientId", "INVALID_CLIENT_ID");
      case ASSET_IDS -> new InvalidField("assetIds", "INVALID_ASSETS");
    };
  }
}
