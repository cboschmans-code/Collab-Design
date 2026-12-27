package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.ReactionRecords;
import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredReactionRepository implements ReactionRepository {

  private final ReactionRecords records;

  StoredReactionRepository(ReactionRecords records) {
    this.records = records;
  }

  @Override
  public boolean add(MessageId messageId, UserId userId, Emoji emoji, Instant now) {
    return records.add(messageId.value(), userId.value(), emoji.value(), now);
  }

  @Override
  public boolean remove(MessageId messageId, UserId userId, Emoji emoji) {
    return records.remove(messageId.value(), userId.value(), emoji.value());
  }
}
