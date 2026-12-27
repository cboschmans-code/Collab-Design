package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "auth", name = "invitations")
class InvitationEntity {
  @Id public UUID id;
  public UUID workspaceId;
  public String email;

  @Enumerated(EnumType.STRING)
  public WorkspaceRole role;

  public UUID invitedBy;
  public Instant expiresAt;
  public Instant acceptedAt;
  public Instant revokedAt;
  public Instant createdAt;
  public Instant updatedAt;
}
