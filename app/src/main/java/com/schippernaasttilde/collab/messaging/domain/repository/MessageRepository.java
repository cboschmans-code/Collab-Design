package com.schippernaasttilde.collab.messaging.domain.repository;

import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface MessageRepository {

  Optional<Message> findById(MessageId id);

  /** Waits for the same message when it is being sent right now. */
  Optional<Message> findSent(UserId author, ClientMessageId clientId);

  void save(Message message);

  /** Counts the reply, and makes both authors participants. */
  void recordReply(Message root, Message reply);

  Set<UserId> threadParticipants(MessageId rootId);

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
