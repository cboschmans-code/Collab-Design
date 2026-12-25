package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class MembershipRepositoryAdapter implements MembershipRepository {

  private final JpaMemberships memberships;
  private final MembershipMapper mapper;

  MembershipRepositoryAdapter(JpaMemberships memberships, MembershipMapper mapper) {
    this.memberships = memberships;
    this.mapper = mapper;
  }

  @Override
  public Optional<Membership> findById(MembershipId id) {
    return memberships.findById(key(id)).map(mapper::toState).map(Membership::restore);
  }

  @Override
  public long countOwners(WorkspaceId workspaceId) {
    return memberships.countByWorkspaceIdAndRole(workspaceId.value(), Role.OWNER);
  }

  @Override
  public void save(Membership membership) {
    memberships.save(mapper.toEntity(membership.state()));
  }

  @Override
  public void delete(Membership membership) {
    memberships.deleteById(key(membership.id()));
  }

  private static MembershipEntity.Key key(MembershipId id) {
    return new MembershipEntity.Key(id.workspaceId().value(), id.userId().value());
  }
}
