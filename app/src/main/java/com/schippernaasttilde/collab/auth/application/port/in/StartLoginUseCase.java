package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.net.URI;

@UseCase
public interface StartLoginUseCase {

  Either<AuthFailure, LoginStarted> handle(StartLogin command);

  /**
   * @param returnTo null for the home page
   * @param browser the value of the login cookie, null when the browser has none
   */
  record StartLogin(String returnTo, String browser) {

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "StartLogin[...]";
    }
  }

  /**
   * @param browser the value to set the login cookie to
   */
  record LoginStarted(URI authorizeUrl, String browser) {}
}
