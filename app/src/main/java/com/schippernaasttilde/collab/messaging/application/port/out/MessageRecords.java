package com.schippernaasttilde.collab.messaging.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The table of messages, with their threads. */
public interface MessageRecords {

  Optional<MessageRecord> findById(UUID id);

  /** Waits for the same message when it is being sent right now. */
  Optional<MessageRecord> findSent(UUID author, UUID clientId);

  /** Writes at once, because rows of other tables refer to it. */
  void save(MessageRecord message);

  /** Counts the reply, and makes both authors participants. */
  void recordReply(MessageRecord root, MessageRecord reply);

  Set<UUID> threadParticipants(UUID rootId);

  /**
   * Removes deleted messages for good. One that still has replies stays, without its content.
   *
   * @return the workspace of each message that was handled, at most {@code limit}
   */
  List<UUID> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit);

  /**
   * Removes messages with everything below them, whether deleted or not.
   *
   * @param limit counts messages that are not replies
   * @return how many were removed, replies included
   */
  int purgeThreads(UUID workspaceId, int limit);

  /** Only when their messages are gone. */
  void purgeChannels(UUID workspaceId);
}
