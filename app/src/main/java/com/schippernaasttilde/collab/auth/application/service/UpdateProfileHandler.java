package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.UpdateProfileUseCase;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class UpdateProfileHandler implements UpdateProfileUseCase {

  private final UserRepository users;
  private final Clock clock;

  public UpdateProfileHandler(UserRepository users, Clock clock) {
    this.users = users;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(UpdateProfile command) {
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
}
