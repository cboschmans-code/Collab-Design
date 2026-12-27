package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Email;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError;
import java.util.List;

/** From the errors of the domain to those of the use cases. No default, so none is forgotten. */
final class AuthFailures {

  private AuthFailures() {}

  static AuthFailure of(AuthError error) {
    return switch (error) {
      case AuthError.InvalidRequest it ->
          new AuthFailure.InvalidRequest(it.errors().stream().map(AuthFailures::field).toList());
      case InvalidInput it -> new AuthFailure.InvalidRequest(List.of(field(it)));
      case SignInError.LoginExpired it -> new AuthFailure.LoginExpired();
      case SignInError.UserDisabled it -> new AuthFailure.UserDisabled();
      case SignInError.SessionInvalid it -> new AuthFailure.SessionInvalid();
      case SignInError.SessionRevoked it -> new AuthFailure.SessionRevoked();
      case SignInError.InvalidClient it -> new AuthFailure.InvalidClient();
      case SignInError.InvalidLogoutToken it -> new AuthFailure.InvalidLogoutToken();
      case SignInError.EmailInUse it -> new AuthFailure.EmailInUse();
      case WorkspaceError.NotFound it -> new AuthFailure.NotFound();
      case WorkspaceError.NotPermitted it -> new AuthFailure.NotPermitted();
      case WorkspaceError.SlugTaken it -> new AuthFailure.SlugTaken();
      case WorkspaceError.LastOwner it -> new AuthFailure.LastOwner();
      case WorkspaceError.LegalHold it -> new AuthFailure.LegalHold();
    };
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidInput.InvalidWorkspaceName it -> Field.WORKSPACE_NAME;
      case InvalidInput.InvalidSlug it -> Field.SLUG;
      case InvalidInput.InvalidDisplayName it -> Field.DISPLAY_NAME;
      case InvalidInput.InvalidTimezone it -> Field.TIMEZONE;
      case InvalidInput.InvalidLegalHoldReason it -> Field.LEGAL_HOLD_REASON;
      case InvalidInput.InvalidEmail it -> new Email(it.index());
      case InvalidInput.InvalidReturnTo it -> Field.RETURN_TO;
    };
  }
}
