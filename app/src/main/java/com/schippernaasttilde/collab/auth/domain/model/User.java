package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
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
      boolean emailVerified,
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
  private boolean emailVerified;
  private DisplayName displayName;
  private UUID avatarAssetId;
  private Timezone timezone;
  private final UserStatus status;
  private Instant lastLoginAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private User(State state) {
    id = new UserId(state.id());
    identity = new IdentityLink(state.idpIssuer(), state.idpSubject());
    email = new EmailAddress(state.email());
    emailVerified = state.emailVerified();
    displayName = new DisplayName(state.displayName());
    avatarAssetId = state.avatarAssetId();
    timezone = new Timezone(state.timezone());
    status = state.status();
    lastLoginAt = state.lastLoginAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  /** For a first sign-in. */
  public static Validation<Seq<InvalidInput>, User> validateThenCreate(
      UserId id,
      IdentityLink identity,
      String email,
      boolean emailVerified,
      String displayName,
      Instant now) {
    return Validation.combine(
            EmailAddress.validateThenCreate(email, 0), DisplayName.validateThenCreate(displayName))
        .ap((validEmail, validName) ->
            new User(
                new State(
                    id.value(),
                    identity.issuer(),
                    identity.subject(),
                    validEmail.value(),
                    emailVerified,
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
  public Either<AuthError, Void> signIn(
      EmailAddress currentEmail, boolean currentEmailVerified, Instant now) {
    if (!isActive()) {
      return Either.left(new UserDisabled());
    }
    email = currentEmail;
    emailVerified = currentEmailVerified;
    lastLoginAt = now;
    updatedAt = now;
    return Either.right(null);
  }

  /** What is null stays as it is. Reports every invalid field together. */
  public Either<AuthError, Void> changeProfile(
      String newDisplayName, UUID newAvatarAssetId, String newTimezone, Instant now) {
    return Validation.combine(
            newDisplayName == null
                ? Validation.<InvalidInput, DisplayName>valid(displayName)
                : DisplayName.validateThenCreate(newDisplayName),
            newTimezone == null
                ? Validation.<InvalidInput, Timezone>valid(timezone)
                : Timezone.validateThenCreate(newTimezone))
        .ap((validName, validTimezone) -> {
          displayName = validName;
          timezone = validTimezone;
          avatarAssetId = newAvatarAssetId == null ? avatarAssetId : newAvatarAssetId;
          updatedAt = now;
          return (Void) null;
        })
        .toEither()
        .mapLeft(errors -> new InvalidRequest(errors.toJavaList()));
  }

  public UserId id() {
    return id;
  }

  public EmailAddress email() {
    return email;
  }

  /** Only then do invitations for the address count. */
  public boolean isEmailVerified() {
    return emailVerified;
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
        emailVerified,
        displayName.value(),
        avatarAssetId,
        timezone.value(),
        status,
        lastLoginAt,
        createdAt,
        updatedAt,
        version);
  }
}
