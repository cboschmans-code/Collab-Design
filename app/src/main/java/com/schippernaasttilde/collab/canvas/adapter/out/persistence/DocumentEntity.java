package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(schema = "canvas", name = "documents")
class DocumentEntity {

  @Id public UUID id;
  public UUID workspaceId;
  public String title;
  public UUID ownerId;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      schema = "canvas",
      name = "document_grants",
      joinColumns = @JoinColumn(name = "document_id"))
  public Set<GrantRow> grants;

  public long currentSnapshotVersion;
  public long stateBytes;

  @Enumerated(EnumType.STRING)
  public ProjectionStatus projectionStatus;

  public Instant lastEditedAt;
  public String thumbnailKey;
  public Instant deletedAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
