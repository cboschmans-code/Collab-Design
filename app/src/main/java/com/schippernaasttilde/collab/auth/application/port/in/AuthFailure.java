package com.schippernaasttilde.collab.auth.application.port.in;

import java.util.List;

/** Why a use case refused, for the adapters. The domain has its own errors, in AuthError. */
public sealed interface AuthFailure {

  /** Every invalid field of one request, at least one. */
  record InvalidRequest(List<InvalidField> fields) implements AuthFailure {}

  record LoginExpired() implements AuthFailure {}

  record UserDisabled() implements AuthFailure {}

  record SessionInvalid() implements AuthFailure {}

  /** A retired refresh token was reused. */
  record SessionRevoked() implements AuthFailure {}

  record InvalidClient() implements AuthFailure {}

  record InvalidLogoutToken() implements AuthFailure {}

  /** By a user with another identity link. */
  record EmailInUse() implements AuthFailure {}

  /** Also when it exists but the caller may not see it. */
  record NotFound() implements AuthFailure {}

  record NotPermitted() implements AuthFailure {}

  record SlugTaken() implements AuthFailure {}

  record LastOwner() implements AuthFailure {}

  record LegalHold() implements AuthFailure {}

  sealed interface InvalidField {}

  enum Field implements InvalidField {
    WORKSPACE_NAME,
    SLUG,
    DISPLAY_NAME,
    TIMEZONE,
    LEGAL_HOLD_REASON,
    RETURN_TO,
    /** The whole list. */
    EMAILS,
    AUDIT_ACTION,
    /** Missing from a sign-in or a session, which answer that with a failure of their own. */
    TOKEN,
    LOGIN_CODE,
    LOGIN_STATE,
    LOGIN_BROWSER
  }

  /** The index is the position in the request. */
  record Email(int index) implements InvalidField {}
}
