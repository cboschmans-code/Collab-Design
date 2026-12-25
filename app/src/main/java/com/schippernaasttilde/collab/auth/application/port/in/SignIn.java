package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import io.vavr.control.Either;
import java.net.URI;

public interface SignIn {

  /**
   * @param browser the value of the login cookie, null when the browser has none
   */
  Either<AuthError, LoginStarted> startLogin(String returnTo, String browser);

  Either<AuthError, SignedIn> completeLogin(CompleteLogin command);

  /**
   * @param browser the value to set the login cookie to
   */
  record LoginStarted(URI authorizeUrl, String browser) {}

  record CompleteLogin(String code, String state, String browser, String userAgent) {}

  record SignedIn(RefreshToken refreshToken, String returnTo) {}
}
