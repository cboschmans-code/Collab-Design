package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.ChannelKind;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Without last_message_at, which {@link ChannelRepositoryAdapter#recordMessage} changes. */
@Entity
@Table(schema = "messaging", name = "channels")
class ChannelEntity {

  @Id public UUID id;
  public UUID workspaceId;

  @Enumerated(EnumType.STRING)
  public ChannelKind kind;

  public String name;
  public String topic;

  @Enumerated(EnumType.STRING)
  public Visibility visibility;

  public String dmKey;
  public UUID createdBy;
  public Instant archivedAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
