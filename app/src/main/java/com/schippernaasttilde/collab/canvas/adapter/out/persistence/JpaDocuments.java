package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface JpaDocuments extends JpaRepository<DocumentEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<DocumentEntity> findWithLockById(UUID id);
}
