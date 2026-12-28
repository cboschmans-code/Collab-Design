package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.RetainWorkspaces;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspacePurge;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles, like the module API that uses it. */
@Service
class RetainWorkspacesHandler implements RetainWorkspaces {

  private final WorkspacePurge workspaces;

  RetainWorkspacesHandler(WorkspacePurge workspaces) {
    this.workspaces = workspaces;
  }

  @Override
  public Set<UUID> underLegalHold() {
    return workspaces.underLegalHold();
  }

  @Override
  public List<UUID> deletedBefore(Instant cutoff) {
    return workspaces.deletedBefore(cutoff);
  }

  @Override
  @UseCaseTransaction
  public void purge(UUID workspaceId) {
    workspaces.purge(workspaceId);
  }
}
