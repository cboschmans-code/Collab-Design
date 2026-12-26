package com.schippernaasttilde.collab.messaging.domain.repository;

import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import java.time.Instant;

public interface ReactionRepository {

  /** Whether it was not there yet. */
  boolean add(MessageId messageId, UserId userId, Emoji emoji, Instant now);

  /** Whether it was there. */
  boolean remove(MessageId messageId, UserId userId, Emoji emoji);
}
