package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.MessageRecords;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredMessageRepository implements MessageRepository {

  private final MessageRecords records;

  StoredMessageRepository(MessageRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Message> findById(MessageId id) {
    return records.findById(id.value()).map(MessageRecordMapper::toDomain);
  }

  @Override
  public Optional<Message> findSent(UserId author, ClientMessageId clientId) {
    return records.findSent(author.value(), clientId.value()).map(MessageRecordMapper::toDomain);
  }

  @Override
  public void save(Message message) {
    records.save(MessageRecordMapper.toRecord(message));
  }

  @Override
  public void recordReply(Message root, Message reply) {
    records.recordReply(MessageRecordMapper.toRecord(root), MessageRecordMapper.toRecord(reply));
  }

  @Override
  public Set<UserId> threadParticipants(MessageId rootId) {
    return records.threadParticipants(rootId.value()).stream()
        .map(UserId::new)
        .collect(Collectors.toSet());
  }

  @Override
  public List<UUID> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    return records.purgeDeletedBefore(cutoff, skipWorkspaces, limit);
  }

  @Override
  public int purgeThreads(UUID workspaceId, int limit) {
    return records.purgeThreads(workspaceId, limit);
  }

  @Override
  public void purgeChannels(UUID workspaceId) {
    records.purgeChannels(workspaceId);
  }
}
