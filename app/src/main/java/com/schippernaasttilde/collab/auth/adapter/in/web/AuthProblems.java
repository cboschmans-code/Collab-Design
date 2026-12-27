package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Email;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.EmailInUse;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidClient;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidLogoutToken;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidRequest;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.LastOwner;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.LegalHold;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.LoginExpired;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.NotFound;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.NotPermitted;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionInvalid;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionRevoked;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SlugTaken;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.UserDisabled;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class AuthProblems {

  record InvalidField(String field, String code) {}

  private AuthProblems() {}

  static ErrorResponseException exception(AuthFailure failure) {
    var problem = of(failure);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  static ProblemDetail of(AuthFailure failure) {
    return switch (failure) {
      case InvalidRequest it -> invalid(it.fields());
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

  private static ProblemDetail invalid(List<AuthFailure.InvalidField> fields) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    problem.setProperty("errors", fields.stream().map(AuthProblems::field).toList());
    return problem;
  }

  private static InvalidField field(AuthFailure.InvalidField invalid) {
    return switch (invalid) {
      case Field.DISPLAY_NAME -> new InvalidField("displayName", "INVALID_DISPLAY_NAME");
      case Field.WORKSPACE_NAME -> new InvalidField("name", "INVALID_WORKSPACE_NAME");
      case Field.SLUG -> new InvalidField("slug", "INVALID_SLUG");
      case Field.TIMEZONE -> new InvalidField("timezone", "INVALID_TIMEZONE");
      case Field.LEGAL_HOLD_REASON -> new InvalidField("reason", "INVALID_LEGAL_HOLD_REASON");
      case Email it -> new InvalidField("emails[" + it.index() + "]", "INVALID_EMAIL");
      case Field.RETURN_TO -> new InvalidField("returnTo", "INVALID_RETURN_TO");
    };
  }

  static String code(AuthFailure failure) {
    return String.valueOf(of(failure).getProperties().get("code"));
  }
}
