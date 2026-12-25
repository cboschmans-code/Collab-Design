package com.schippernaasttilde.collab.auth.domain.error;

import java.util.List;

/**
 * Every expected failure of this module. No error carries an email address, token or code, because
 * errors may be logged.
 */
public sealed interface AuthError {

  sealed interface InvalidInput extends AuthError {
    record InvalidDisplayName() implements InvalidInput {}

    /** The index is the position in the request. */
    record InvalidEmail(int index) implements InvalidInput {}

    record InvalidReturnTo() implements InvalidInput {}
  }

  /** A failed Validation, as one Left. */
  record InvalidRequest(List<InvalidInput> errors) implements AuthError {}

  sealed interface SignInError extends AuthError {
    record LoginExpired() implements SignInError {}

    record UserDisabled() implements SignInError {}

    record SessionInvalid() implements SignInError {}

    /** A retired refresh token was reused. */
    record SessionRevoked() implements SignInError {}

    record InvalidClient() implements SignInError {}

    record InvalidLogoutToken() implements SignInError {}

    /** By a user with another identity link. */
    record EmailInUse() implements SignInError {}
  }

  /** Also when it exists but the caller may not see it. */
  record NotFound() implements AuthError {}
}
