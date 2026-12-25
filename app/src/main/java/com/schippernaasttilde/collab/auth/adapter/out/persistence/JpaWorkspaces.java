package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaWorkspaces extends JpaRepository<WorkspaceEntity, UUID> {
  boolean existsBySlug(String slug);
}
