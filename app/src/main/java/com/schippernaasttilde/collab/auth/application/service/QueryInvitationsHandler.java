package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.QueryInvitations;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class QueryInvitationsHandler implements QueryInvitations {

  private final WorkspaceAccess access;
  private final WorkspaceQueries queries;
  private final Clock clock;

  public QueryInvitationsHandler(WorkspaceAccess access, WorkspaceQueries queries, Clock clock) {
    this.access = access;
    this.queries = queries;
    this.clock = clock;
  }

  @Override
  public Either<AuthFailure, List<InvitationView>> list(UUID actorId, UUID workspaceId) {
    return access
        .manager(actorId, workspaceId)
        .map(it -> queries.pendingInvitations(workspaceId, clock.instant()))
        .mapLeft(AuthFailures::of);
  }
}
