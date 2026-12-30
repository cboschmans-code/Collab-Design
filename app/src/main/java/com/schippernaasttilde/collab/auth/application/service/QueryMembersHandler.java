package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.QueryMembers;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class QueryMembersHandler implements QueryMembers {

  private final WorkspaceAccess access;
  private final MemberQueries queries;

  public QueryMembersHandler(WorkspaceAccess access, MemberQueries queries) {
    this.access = access;
    this.queries = queries;
  }

  @Override
  public Either<AuthFailure, List<MemberView>> listMembers(
      UUID actorId, UUID workspaceId, String query, UUID after, int limit) {
    return access
        .member(actorId, workspaceId)
        .map(it -> queries.members(workspaceId, query, after, limit))
        .mapLeft(AuthFailures::of);
  }
}
