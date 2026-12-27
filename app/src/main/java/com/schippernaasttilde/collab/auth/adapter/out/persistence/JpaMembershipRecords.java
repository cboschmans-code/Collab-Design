package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.adapter.out.persistence.MembershipEntity.Key;
import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecord;
import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecords;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class JpaMembershipRecords implements MembershipRecords {

  private final JpaMemberships memberships;
  private final MembershipMapper mapper;

  JpaMembershipRecords(JpaMemberships memberships, MembershipMapper mapper) {
    this.memberships = memberships;
    this.mapper = mapper;
  }

  @Override
  public Optional<MembershipRecord> findById(UUID workspaceId, UUID userId) {
    return memberships.findById(new Key(workspaceId, userId)).map(mapper::toRecord);
  }

  @Override
  public long countOwners(UUID workspaceId) {
    return memberships.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.OWNER);
  }

  @Override
  public void save(MembershipRecord membership) {
    memberships.save(mapper.toEntity(membership));
  }

  @Override
  public void delete(UUID workspaceId, UUID userId) {
    memberships.deleteById(new Key(workspaceId, userId));
  }
}
