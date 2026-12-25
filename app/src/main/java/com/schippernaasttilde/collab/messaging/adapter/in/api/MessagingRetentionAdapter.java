package com.schippernaasttilde.collab.messaging.adapter.in.api;

import com.schippernaasttilde.collab.messaging.MessagingRetention;
import com.schippernaasttilde.collab.messaging.application.port.in.PurgeMessages;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class MessagingRetentionAdapter implements MessagingRetention {

  private final PurgeMessages messages;

  MessagingRetentionAdapter(PurgeMessages messages) {
    this.messages = messages;
  }

  @Override
  public int purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces) {
    return messages.purgeDeletedBefore(cutoff, skipWorkspaces);
  }
}
