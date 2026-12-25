package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "assets", name = "assets")
class AssetEntity {
  @Id public UUID id;
  public UUID workspaceId;

  @Enumerated(EnumType.STRING)
  public OwnerKind ownerType;

  public UUID ownerId;
  public UUID uploadedBy;
  public String fileName;
  public String contentType;
  public long sizeBytes;
  public String objectKey;

  @Enumerated(EnumType.STRING)
  public Status status;

  @Enumerated(EnumType.STRING)
  public ScanStatus scanStatus;

  @Column(columnDefinition = "text[]")
  public String[] thumbnailKeys;

  public Integer width;
  public Integer height;
  public String sha256;
  public Instant deletedAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
