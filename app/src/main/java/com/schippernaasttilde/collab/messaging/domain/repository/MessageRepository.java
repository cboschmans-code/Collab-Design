package com.schippernaasttilde.collab.messaging.domain.repository;

import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import java.time.Instant;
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
   * @return how many were handled, at most {@code limit}
   */
  int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit);
}
