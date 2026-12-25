package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Without the thread's counts, which {@link MessageRepositoryAdapter#recordReply} changes. */
@Entity
@Table(schema = "messaging", name = "messages")
class MessageEntity {

  @Id public UUID id;
  public UUID workspaceId;
  public UUID channelId;
  public UUID threadRootId;
  public UUID authorId;
  public UUID clientId;
  public String text;

  @Column(columnDefinition = "uuid[]")
  public UUID[] mentions;

  public boolean mentionsEveryone;

  @Column(columnDefinition = "uuid[]")
  public UUID[] assetIds;

  public Instant editedAt;
  public Instant deletedAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
