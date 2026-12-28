package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ManageProfile;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class ManageProfileHandler implements ManageProfile {

  private final UserRepository users;
  private final MemberQueries members;
  private final WorkspaceQueries workspaces;
  private final Clock clock;

  public ManageProfileHandler(
      UserRepository users, MemberQueries members, WorkspaceQueries workspaces, Clock clock) {
    this.users = users;
    this.members = members;
    this.workspaces = workspaces;
    this.clock = clock;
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
  @UseCaseTransaction
  public Either<AuthFailure, Void> updateProfile(UpdateProfile command) {
    return users
        .findById(new UserId(command.userId()))
        .<Either<AuthError, User>>map(Either::right)
        .orElseGet(() -> Either.left(new NotFound()))
        .flatMap(user ->
            user.changeProfile(
                    command.displayName(),
                    command.avatarAssetId(),
                    command.timezone(),
                    clock.instant())
                .peek(ok -> users.save(user)))
        .mapLeft(AuthFailures::of);
  }

  @Override
  public List<UserSummary> findUsers(UUID callerId, Collection<UUID> ids) {
    return members.usersSharingAWorkspace(callerId, ids);
  }
}
