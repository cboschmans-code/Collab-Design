package com.schippernaasttilde.collab.auth.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The table of members. */
public interface MembershipRecords {

  Optional<MembershipRecord> findById(UUID workspaceId, UUID userId);

  long countOwners(UUID workspaceId);

  void save(MembershipRecord membership);

  void delete(UUID workspaceId, UUID userId);
}
