package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface JpaUsers extends JpaRepository<UserEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<UserEntity> findByIdpIssuerAndIdpSubject(String issuer, String subject);

  Optional<UserEntity> findByEmail(String email);

  boolean existsByEmail(String email);
}
