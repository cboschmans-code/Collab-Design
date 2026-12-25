package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaUsers extends JpaRepository<UserEntity, UUID> {

  Optional<UserEntity> findByIdpIssuerAndIdpSubject(String issuer, String subject);

  Optional<UserEntity> findByEmail(String email);

  boolean existsByEmail(String email);
}
