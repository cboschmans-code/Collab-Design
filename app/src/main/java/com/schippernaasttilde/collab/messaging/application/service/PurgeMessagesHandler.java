package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.PurgeMessages;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles: the worker decides when to purge. Each batch has its own transaction. */
@Service
class PurgeMessagesHandler implements PurgeMessages {

  private static final int BATCH = 500;

  private final MessageRepository messages;

  PurgeMessagesHandler(MessageRepository messages) {
    this.messages = messages;
  }

  @Override
  public Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces) {
    var total = new HashMap<UUID, Integer>();
    List<UUID> workspaces;
    do {
      workspaces = messages.purgeDeletedBefore(cutoff, skipWorkspaces, BATCH);
      workspaces.forEach(it -> total.merge(it, 1, Integer::sum));
    } while (workspaces.size() == BATCH);
    return total;
  }

  @Override
  public int purgeWorkspace(UUID workspaceId) {
    var total = 0;
    int purged;
    do {
      purged = messages.purgeThreads(workspaceId, BATCH);
      total += purged;
    } while (purged > 0);
    messages.purgeChannels(workspaceId);
    return total;
  }
}
