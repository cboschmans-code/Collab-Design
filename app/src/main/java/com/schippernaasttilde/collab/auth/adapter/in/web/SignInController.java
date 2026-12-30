package com.schippernaasttilde.collab.auth.adapter.in.web;

import static com.schippernaasttilde.collab.auth.adapter.in.web.AuthProblems.valid;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.LoginExpired;
import com.schippernaasttilde.collab.auth.application.port.in.CompleteLoginUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.CompleteLoginUseCase.CompleteLogin;
import com.schippernaasttilde.collab.auth.application.port.in.StartLoginUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.StartLoginUseCase.StartLogin;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.contracts.auth.api.SignInApi;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;

/** A browser navigates to these, so what goes wrong is shown as a page. */
@RestController
@Profile("app")
class SignInController implements SignInApi {

  private static final Logger LOG = LoggerFactory.getLogger(SignInController.class);

  private static final String PAGE =
      """
      <!doctype html>
      <html lang="en">
      <head><meta charset="utf-8"><title>Sign-in did not finish</title></head>
      <body>
      <h1>Sign-in did not finish</h1>
      <p>%s</p>
      <p><a href="/api/v1/auth/login">Try again</a></p>
      <p><small>%s</small></p>
      </body>
      </html>
      """;

  /** Leaves the generated method, whose response has no body, with an error page. */
  private static final class SignInFailed extends RuntimeException {
    private final transient AuthFailure error;

    SignInFailed(AuthFailure error) {
      super(null, null, false, false);
      this.error = error;
    }
  }

  private final StartLoginUseCase startLogin;
  private final CompleteLoginUseCase completeLogin;
  private final HttpServletRequest request;
  private final MeterRegistry meters;

  SignInController(
      StartLoginUseCase startLogin,
      CompleteLoginUseCase completeLogin,
      HttpServletRequest request,
      MeterRegistry meters) {
    this.startLogin = startLogin;
    this.completeLogin = completeLogin;
    this.request = request;
    this.meters = meters;
  }

  @Override
  public ResponseEntity<Void> startLogin(String returnTo, String browser) {
    var started =
        startLogin
            .handle(new StartLogin(returnTo, browser))
            .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.status(HttpStatus.FOUND)
        .location(started.authorizeUrl())
        .header(HttpHeaders.SET_COOKIE, AuthCookies.login(started.browser()).toString())
        .build();
  }

  @Override
  public ResponseEntity<Void> completeLogin(String code, String state, String browser) {
    var signedIn =
        valid(
                CompleteLogin.validateThenCreate(
                    code, state, browser, request.getHeader(HttpHeaders.USER_AGENT)),
                new LoginExpired())
            .flatMap(completeLogin::handle)
            .getOrElseThrow(SignInFailed::new);
    count("SUCCESS");
    return ResponseEntity.status(HttpStatus.FOUND)
        .location(URI.create(signedIn.returnTo()))
        .header(HttpHeaders.SET_COOKIE, AuthCookies.refresh(signedIn.refreshToken()).toString())
        .build();
  }

  @ExceptionHandler
  ResponseEntity<String> failed(SignInFailed failure) {
    var problem = AuthProblems.of(failure.error);
    var code = AuthProblems.code(failure.error);
    count(code);
    var text =
        switch (code) {
          case "LOGIN_EXPIRED" -> "It took too long, or it was started in another browser.";
          case "USER_DISABLED" -> "Your account is disabled. Ask an administrator for help.";
          case "EMAIL_IN_USE" ->
              "Another account already uses your email address. Ask an administrator for help.";
          default -> "Your account has no valid name or email address.";
        };
    return page(HttpStatus.valueOf(problem.getStatus()), text, code);
  }

  @ExceptionHandler({DependencyUnavailable.class, DataAccessException.class})
  ResponseEntity<String> unavailable(RuntimeException e) {
    LOG.warn("Could not sign someone in", e);
    count("UNAVAILABLE");
    return page(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Signing in does not work right now. Please try again in a moment.",
        "UNAVAILABLE");
  }

  private static ResponseEntity<String> page(HttpStatus status, String text, String code) {
    return ResponseEntity.status(status)
        .contentType(MediaType.TEXT_HTML)
        .body(PAGE.formatted(text, code));
  }

  private void count(String result) {
    meters.counter("auth.logins", "result", result).increment();
  }
}
