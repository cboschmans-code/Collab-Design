package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider.Identity;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.EmailInUse;
import com.schippernaasttilde.collab.auth.domain.model.DisplayName;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;

/**
 * Creates or updates the user who signs in, and accepts their invitations. Apart from {@link
 * SignInHandler}, so that no database transaction is open while Keycloak is called.
 */
public class UserProvisioning {

  private final UserRepository users;
  private final ManageInvitationsHandler invitations;
  private final IdGenerator ids;
  private final Clock clock;

  public UserProvisioning(
      UserRepository users, ManageInvitationsHandler invitations, IdGenerator ids, Clock clock) {
    this.users = users;
    this.invitations = invitations;
    this.ids = ids;
    this.clock = clock;
  }

  @UseCaseTransaction
  public Either<AuthError, UserId> signIn(Identity identity) {
    return users
        .findByIdentityForUpdate(link(identity))
        .map(user -> update(user, identity))
        .orElseGet(() -> create(identity));
  }

  private Either<AuthError, UserId> create(Identity identity) {
    return User.validateThenCreate(
            new UserId(ids.next()),
            link(identity),
            identity.email(),
            identity.emailVerified(),
            shorten(identity.displayName()),
            clock.instant())
        .toEither()
        .<AuthError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
        .flatMap(user -> users.isEmailInUse(user.email()) ? emailInUse() : save(user));
  }

  private Either<AuthError, UserId> update(User user, Identity identity) {
    return EmailAddress.validateThenCreate(identity.email(), 0)
        .toEither()
        .<AuthError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .flatMap(email ->
            !email.equals(user.email()) && users.isEmailInUse(email)
                ? emailInUse()
                : user.signIn(email, identity.emailVerified(), clock.instant())
                    .flatMap(done -> save(user)));
  }

  private Either<AuthError, UserId> save(User user) {
    users.save(user);
    invitations.acceptPendingFor(user);
    return Either.right(user.id());
  }

  private static IdentityLink link(Identity identity) {
    return new IdentityLink(identity.issuer(), identity.subject());
  }

  private static Either<AuthError, UserId> emailInUse() {
    return Either.left(new EmailInUse());
  }

  /** Keycloak allows longer names than we do. That should not keep anyone from signing in. */
  private static String shorten(String name) {
    return name != null && name.length() > DisplayName.MAX_LENGTH
        ? name.substring(0, DisplayName.MAX_LENGTH)
        : name;
  }
}
