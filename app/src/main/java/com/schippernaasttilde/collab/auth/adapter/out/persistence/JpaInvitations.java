package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaInvitations extends JpaRepository<InvitationEntity, UUID> {

  Optional<InvitationEntity> findByWorkspaceIdAndEmailAndAcceptedAtIsNullAndRevokedAtIsNull(
      UUID workspaceId, String email);

  List<InvitationEntity> findByEmailAndAcceptedAtIsNullAndRevokedAtIsNull(String email);
}
