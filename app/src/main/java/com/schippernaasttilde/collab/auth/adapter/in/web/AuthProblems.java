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
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class AuthProblems {

  record InvalidField(String field, String code) {}

  private AuthProblems() {}

  /** A command as the use cases take it, or the refusal that says what is wrong with it. */
  static <T> Either<AuthFailure, T> valid(Validation<Seq<AuthFailure.InvalidField>, T> command) {
    return command.toEither().mapLeft(fields -> new InvalidRequest(fields.toJavaList()));
  }

  /** For who has no session yet, or not anymore: that is not a bad request. */
  static <T> Either<AuthFailure, T> valid(
      Validation<Seq<AuthFailure.InvalidField>, T> command, AuthFailure otherwise) {
    return command.toEither().mapLeft(fields -> otherwise);
  }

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
      case Field.EMAILS -> new InvalidField("emails", "INVALID_EMAILS");
      case Field.AUDIT_ACTION -> new InvalidField("action", "INVALID_ACTION");
      case Field.TOKEN -> new InvalidField("token", "INVALID_TOKEN");
      case Field.LOGIN_CODE -> new InvalidField("code", "INVALID_CODE");
      case Field.LOGIN_STATE -> new InvalidField("state", "INVALID_STATE");
      case Field.LOGIN_BROWSER -> new InvalidField("browser", "INVALID_BROWSER");
    };
  }

  static String code(AuthFailure failure) {
    return String.valueOf(of(failure).getProperties().get("code"));
  }
}
