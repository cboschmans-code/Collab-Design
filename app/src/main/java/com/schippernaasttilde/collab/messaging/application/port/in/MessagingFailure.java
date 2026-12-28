package com.schippernaasttilde.collab.messaging.application.port.in;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Why a use case refused, for the adapters. The domain has its own errors, in MessagingError. */
public sealed interface MessagingFailure {

  /** Every invalid field of one request, at least one. */
  record InvalidRequest(List<InvalidField> fields) implements MessagingFailure {}

  record NotPermitted() implements MessagingFailure {}

  /** Also when the caller is not a member. */
  record WorkspaceNotFound() implements MessagingFailure {}

  /** Also when it exists but the caller may not see it. */
  record ChannelNotFound() implements MessagingFailure {}

  record MemberNotFound() implements MessagingFailure {}

  record NameTaken() implements MessagingFailure {}

  record Archived() implements MessagingFailure {}

  record DmNotEditable() implements MessagingFailure {}

  record LastChannelOwner() implements MessagingFailure {}

  /** Also when it exists but the caller may not see it. */
  record MessageNotFound() implements MessagingFailure {}

  record AlreadyDeleted() implements MessagingFailure {}

  record EditWindowClosed() implements MessagingFailure {}

  record ReplyToReply() implements MessagingFailure {}

  /** With the files that were refused. */
  record AttachmentNotAllowed(Set<UUID> assetIds) implements MessagingFailure {}

  enum InvalidField {
    CHANNEL_NAME,
    TOPIC,
    TEXT,
    EMOJI,
    DM_MEMBERS,
    MEMBER_IDS,
    USER_IDS,
    CLIENT_ID,
    ASSET_IDS
  }
}
