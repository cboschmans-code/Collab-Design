package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecord;
import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecords;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class JpaInvitationRecords implements InvitationRecords {

  private final JpaInvitations invitations;
  private final InvitationMapper mapper;

  JpaInvitationRecords(JpaInvitations invitations, InvitationMapper mapper) {
    this.invitations = invitations;
    this.mapper = mapper;
  }

  @Override
  public Optional<InvitationRecord> findById(UUID id) {
    return invitations.findById(id).map(mapper::toRecord);
  }

  @Override
  public Optional<InvitationRecord> findOpen(UUID workspaceId, String email) {
    return invitations
        .findByWorkspaceIdAndEmailAndAcceptedAtIsNullAndRevokedAtIsNull(workspaceId, email)
        .map(mapper::toRecord);
  }

  @Override
  public List<InvitationRecord> findOpen(String email) {
    return invitations.findByEmailAndAcceptedAtIsNullAndRevokedAtIsNull(email).stream()
        .map(mapper::toRecord)
        .toList();
  }

  @Override
  public void save(InvitationRecord invitation) {
    invitations.save(mapper.toEntity(invitation));
  }
}
