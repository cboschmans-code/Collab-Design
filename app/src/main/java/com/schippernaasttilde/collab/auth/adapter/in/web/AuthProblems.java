package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidDisplayName;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidEmail;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidLegalHoldReason;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidReturnTo;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidSlug;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidTimezone;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidWorkspaceName;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.EmailInUse;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.InvalidClient;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.InvalidLogoutToken;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.LoginExpired;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.SessionInvalid;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.SessionRevoked;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.UserDisabled;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.LastOwner;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.LegalHold;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotPermitted;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.SlugTaken;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class AuthProblems {

  record InvalidField(String field, String code) {}

  private AuthProblems() {}

  static ErrorResponseException exception(AuthError error) {
    var problem = of(error);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  static ProblemDetail of(AuthError error) {
    return switch (error) {
      case InvalidRequest it -> invalid(it.errors());
      case InvalidInput it -> invalid(List.of(it));
      case LoginExpired it -> Problems.of(HttpStatus.BAD_REQUEST, "LOGIN_EXPIRED");
      case InvalidLogoutToken it -> Problems.of(HttpStatus.BAD_REQUEST, "INVALID_LOGOUT_TOKEN");
      case SessionInvalid it -> Problems.of(HttpStatus.UNAUTHORIZED, "SESSION_INVALID");
      case SessionRevoked it -> Problems.of(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED");
      case InvalidClient it -> Problems.of(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT");
      case UserDisabled it -> Problems.of(HttpStatus.FORBIDDEN, "USER_DISABLED");
      case NotFound it -> Problems.of(HttpStatus.NOT_FOUND, "NOT_FOUND");
      case NotPermitted it -> Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED");
      case SlugTaken it -> Problems.of(HttpStatus.CONFLICT, "SLUG_TAKEN");
      case LastOwner it -> Problems.of(HttpStatus.CONFLICT, "LAST_OWNER");
      case LegalHold it -> Problems.of(HttpStatus.CONFLICT, "LEGAL_HOLD");
      case EmailInUse it -> Problems.of(HttpStatus.CONFLICT, "EMAIL_IN_USE");
    };
  }

  private static ProblemDetail invalid(List<InvalidInput> errors) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", errors.stream().map(AuthProblems::field).toList());
    return problem;
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidDisplayName it -> new InvalidField("displayName", "INVALID_DISPLAY_NAME");
      case InvalidWorkspaceName it -> new InvalidField("name", "INVALID_WORKSPACE_NAME");
      case InvalidSlug it -> new InvalidField("slug", "INVALID_SLUG");
      case InvalidTimezone it -> new InvalidField("timezone", "INVALID_TIMEZONE");
      case InvalidLegalHoldReason it -> new InvalidField("reason", "INVALID_LEGAL_HOLD_REASON");
      case InvalidEmail it -> new InvalidField("emails[" + it.index() + "]", "INVALID_EMAIL");
      case InvalidReturnTo it -> new InvalidField("returnTo", "INVALID_RETURN_TO");
    };
  }

  static String code(AuthError error) {
    return String.valueOf(of(error).getProperties().get("code"));
  }
}
