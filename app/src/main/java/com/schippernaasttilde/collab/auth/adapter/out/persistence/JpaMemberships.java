package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaMemberships extends JpaRepository<MembershipEntity, MembershipEntity.Key> {
  long countByWorkspaceIdAndRole(UUID workspaceId, WorkspaceRole role);
}
