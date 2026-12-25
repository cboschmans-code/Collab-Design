package com.schippernaasttilde.collab.messaging.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A deleted message has no text, mentions, assets or reactions.
 *
 * @param participantIds the first 5 people in the thread
 */
public record MessageView(
    UUID id,
    UUID channelId,
    UUID threadRootId,
    UUID authorId,
    UUID clientId,
    String text,
    List<UUID> mentions,
    boolean mentionsEveryone,
    List<UUID> assetIds,
    int replyCount,
    Instant lastReplyAt,
    List<UUID> participantIds,
    List<ReactionView> reactions,
    boolean deleted,
    Instant createdAt,
    Instant editedAt) {

  /**
   * @param userIds the first 20
   * @param mine the caller is one of them
   */
  public record ReactionView(String emoji, int count, List<UUID> userIds, boolean mine) {}
}
