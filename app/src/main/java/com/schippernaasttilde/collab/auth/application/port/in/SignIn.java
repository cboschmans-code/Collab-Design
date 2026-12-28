package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.net.URI;

@UseCase
public interface SignIn {

  /**
   * @param browser the value of the login cookie, null when the browser has none
   */
  Either<AuthFailure, LoginStarted> startLogin(String returnTo, String browser);

  Either<AuthFailure, SignedIn> completeLogin(CompleteLogin command);

  /**
   * @param browser the value to set the login cookie to
   */
  record LoginStarted(URI authorizeUrl, String browser) {}

  record CompleteLogin(String code, String state, String browser, String userAgent) {}

  record SignedIn(RefreshToken refreshToken, String returnTo) {}
}
