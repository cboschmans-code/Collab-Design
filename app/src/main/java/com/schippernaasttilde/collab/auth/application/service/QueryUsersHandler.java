package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.QueryUsers;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class QueryUsersHandler implements QueryUsers {

  private final MemberQueries members;
  private final WorkspaceQueries workspaces;

  public QueryUsersHandler(MemberQueries members, WorkspaceQueries workspaces) {
    this.members = members;
    this.workspaces = workspaces;
  }

  @Override
  public Either<AuthFailure, Me> me(UUID userId) {
    return members.users(List.of(userId)).stream()
        .findFirst()
        .<Either<AuthError, Me>>map(
            user -> Either.right(new Me(user, workspaces.workspacesOf(userId))))
        .orElseGet(() -> Either.left(new NotFound()))
        .mapLeft(AuthFailures::of);
  }

  @Override
  public List<UserSummary> findUsers(UUID callerId, Collection<UUID> ids) {
    return members.usersSharingAWorkspace(callerId, ids);
  }
}
