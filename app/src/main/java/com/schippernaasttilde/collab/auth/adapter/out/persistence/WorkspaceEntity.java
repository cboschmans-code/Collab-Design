package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "auth", name = "workspaces")
class WorkspaceEntity {
  @Id public UUID id;
  public String name;
  public String slug;
  public UUID createdBy;
  public boolean legalHold;
  public String legalHoldReason;
  public UUID legalHoldSetBy;
  public Instant legalHoldSetAt;
  public Instant deletedAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
