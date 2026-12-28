package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Tells people about what others did. Can be repeated. */
@UseCase
public interface Notify {

  /**
   * @param threadRootId null when it is not a reply
   */
  record PostedMessage(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID messageId,
      UUID channelId,
      UUID threadRootId,
      UUID authorId,
      String text,
      Set<UUID> mentioned,
      Set<UUID> audience) {}

  record SharedDocument(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID documentId,
      String title,
      UUID sharedBy,
      Set<UUID> audience) {}

  /**
   * @param text with mentions as ids
   */
  record PostedComment(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID documentId,
      String title,
      UUID threadId,
      UUID authorId,
      String text,
      Set<UUID> mentioned,
      Set<UUID> audience) {}

  void onMessageCreated(PostedMessage message);

  void onDocumentShared(SharedDocument document);

  void onCommentCreated(PostedComment comment);
}
