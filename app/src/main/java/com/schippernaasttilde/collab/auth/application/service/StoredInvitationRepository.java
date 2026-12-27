package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecords;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import java.util.List;
import java.util.Optional;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
public class StoredInvitationRepository implements InvitationRepository {

  private final InvitationRecords records;

  public StoredInvitationRepository(InvitationRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Invitation> findById(InvitationId id) {
    return records.findById(id.value()).map(InvitationRecordMapper::toDomain);
  }

  @Override
  public Optional<Invitation> findOpen(WorkspaceId workspaceId, EmailAddress email) {
    return records
        .findOpen(workspaceId.value(), email.value())
        .map(InvitationRecordMapper::toDomain);
  }

  @Override
  public List<Invitation> findOpen(EmailAddress email) {
    return records.findOpen(email.value()).stream().map(InvitationRecordMapper::toDomain).toList();
  }

  @Override
  public void save(Invitation invitation) {
    records.save(InvitationRecordMapper.toRecord(invitation));
  }
}
