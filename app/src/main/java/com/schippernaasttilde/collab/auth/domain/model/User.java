package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.UserDisabled;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** Someone who has signed in at least once. */
@AggregateRoot
public final class User {

  private static final String DEFAULT_TIMEZONE = "Europe/Brussels";

  /** Plain values, for storing a user and reading it back. The version is null until then. */
  public record State(
      UUID id,
      String idpIssuer,
      String idpSubject,
      String email,
      String displayName,
      UUID avatarAssetId,
      String timezone,
      UserStatus status,
      Instant lastLoginAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  @Identity private final UserId id;
  private final IdentityLink identity;
  private EmailAddress email;
  private final DisplayName displayName;
  private final UUID avatarAssetId;
  private final String timezone;
  private final UserStatus status;
  private Instant lastLoginAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private User(State state) {
    id = new UserId(state.id());
    identity = new IdentityLink(state.idpIssuer(), state.idpSubject());
    email = new EmailAddress(state.email());
    displayName = new DisplayName(state.displayName());
    avatarAssetId = state.avatarAssetId();
    timezone = state.timezone();
    status = state.status();
    lastLoginAt = state.lastLoginAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  /** For a first sign-in. */
  public static Validation<Seq<InvalidInput>, User> validateThenCreate(
      UserId id, IdentityLink identity, String email, String displayName, Instant now) {
    return Validation.combine(
            EmailAddress.validateThenCreate(email, 0), DisplayName.validateThenCreate(displayName))
        .ap((validEmail, validName) ->
            new User(
                new State(
                    id.value(),
                    identity.issuer(),
                    identity.subject(),
                    validEmail.value(),
                    validName.value(),
                    null,
                    DEFAULT_TIMEZONE,
                    UserStatus.ACTIVE,
                    now,
                    now,
                    now,
                    null)));
  }

  /** Reads back what {@link #state()} returned. */
  public static User restore(State state) {
    return new User(state);
  }

  /** Every sign-in takes over the email address. The display name is the user's own. */
  public Either<AuthError, Void> signIn(EmailAddress currentEmail, Instant now) {
    if (!isActive()) {
      return Either.left(new UserDisabled());
    }
    email = currentEmail;
    lastLoginAt = now;
    updatedAt = now;
    return Either.right(null);
  }

  public UserId id() {
    return id;
  }

  public EmailAddress email() {
    return email;
  }

  public boolean isActive() {
    return status == UserStatus.ACTIVE;
  }

  public State state() {
    return new State(
        id.value(),
        identity.issuer(),
        identity.subject(),
        email.value(),
        displayName.value(),
        avatarAssetId,
        timezone,
        status,
        lastLoginAt,
        createdAt,
        updatedAt,
        version);
  }
}
