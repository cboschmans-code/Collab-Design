package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecords;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import java.util.Optional;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
public class StoredMembershipRepository implements MembershipRepository {

  private final MembershipRecords records;

  public StoredMembershipRepository(MembershipRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Membership> findById(MembershipId id) {
    return records
        .findById(id.workspaceId().value(), id.userId().value())
        .map(MembershipRecordMapper::toDomain);
  }

  @Override
  public long countOwners(WorkspaceId workspaceId) {
    return records.countOwners(workspaceId.value());
  }

  @Override
  public void save(Membership membership) {
    records.save(MembershipRecordMapper.toRecord(membership));
  }

  @Override
  public void delete(Membership membership) {
    var id = membership.id();
    records.delete(id.workspaceId().value(), id.userId().value());
  }
}
