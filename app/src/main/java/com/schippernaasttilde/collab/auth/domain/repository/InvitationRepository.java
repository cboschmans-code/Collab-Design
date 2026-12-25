package com.schippernaasttilde.collab.auth.domain.repository;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import java.util.List;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface InvitationRepository {

  Optional<Invitation> findById(InvitationId id);

  /** Not accepted or revoked, but possibly expired. There is at most one. */
  Optional<Invitation> findOpen(WorkspaceId workspaceId, EmailAddress email);

  /** The same, in every workspace. */
  List<Invitation> findOpen(EmailAddress email);

  void save(Invitation invitation);
}
