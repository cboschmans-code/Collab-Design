package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;

/** When the browser comes back from Keycloak. */
@UseCase
public interface CompleteLoginUseCase {

  Either<AuthFailure, SignedIn> handle(CompleteLogin command);

  /**
   * @param userAgent null when the browser does not tell
   */
  record CompleteLogin(String code, String state, String browser, String userAgent) {

    public CompleteLogin {
      if (!Input.isText(code) || !Input.isText(state) || !Input.isText(browser)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, CompleteLogin> validateThenCreate(
        String code, String state, String browser, String userAgent) {
      return Validation.combine(
              Input.<InvalidField>text(code, Field.LOGIN_CODE),
              Input.<InvalidField>text(state, Field.LOGIN_STATE),
              Input.<InvalidField>text(browser, Field.LOGIN_BROWSER))
          .ap((validCode, validState, validBrowser) ->
              new CompleteLogin(validCode, validState, validBrowser, userAgent));
    }

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "CompleteLogin[...]";
    }
  }

  record SignedIn(RefreshToken refreshToken, String returnTo) {}
}
