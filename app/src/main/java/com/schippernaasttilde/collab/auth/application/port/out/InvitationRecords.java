package com.schippernaasttilde.collab.auth.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The table of invitations. */
public interface InvitationRecords {

  Optional<InvitationRecord> findById(UUID id);

  /** Not accepted or revoked, but possibly expired. There is at most one. */
  Optional<InvitationRecord> findOpen(UUID workspaceId, String email);

  /** The same, in every workspace. */
  List<InvitationRecord> findOpen(String email);

  void save(InvitationRecord invitation);
}
