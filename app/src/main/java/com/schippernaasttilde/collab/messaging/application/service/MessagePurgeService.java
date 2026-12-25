package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.PurgeMessages;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles: the worker decides when to purge. Each batch has its own transaction. */
@Service
class MessagePurgeService implements PurgeMessages {

  private static final int BATCH = 500;

  private final MessageRepository messages;

  MessagePurgeService(MessageRepository messages) {
    this.messages = messages;
  }

  @Override
  public int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces) {
    var total = 0;
    int purged;
    do {
      purged = messages.purgeDeletedBefore(cutoff, skipWorkspaces, BATCH);
      total += purged;
    } while (purged == BATCH);
    return total;
  }
}
