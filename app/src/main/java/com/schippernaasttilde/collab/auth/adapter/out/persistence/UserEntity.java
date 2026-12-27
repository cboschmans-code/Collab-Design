package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Public fields, because MapStruct only sees those or accessors. */
@Entity
@Table(schema = "auth", name = "users")
class UserEntity {
  @Id public UUID id;
  public String idpIssuer;
  public String idpSubject;
  public String email;
  public boolean emailVerified;
  public String displayName;
  public UUID avatarAssetId;
  public String timezone;

  public String status;

  public Instant lastLoginAt;
  public Instant createdAt;
  public Instant updatedAt;
  @Version public Long version;
}
