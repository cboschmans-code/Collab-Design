package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Role;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "auth", name = "workspace_members")
@IdClass(MembershipEntity.Key.class)
class MembershipEntity {
  @Id public UUID workspaceId;
  @Id public UUID userId;

  @Enumerated(EnumType.STRING)
  public Role role;

  public UUID invitedBy;
  public Instant joinedAt;

  record Key(UUID workspaceId, UUID userId) implements Serializable {}
}
