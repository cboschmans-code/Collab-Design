package com.schippernaasttilde.collab.auth.domain.repository;

import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface MembershipRepository {

  Optional<Membership> findById(MembershipId id);

  long countOwners(WorkspaceId workspaceId);

  void save(Membership membership);

  void delete(Membership membership);
}
