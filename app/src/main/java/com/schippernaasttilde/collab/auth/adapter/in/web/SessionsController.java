package com.schippernaasttilde.collab.auth.adapter.in.web;

import static com.schippernaasttilde.collab.auth.adapter.in.web.AuthProblems.valid;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidLogoutToken;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionInvalid;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionRevoked;
import com.schippernaasttilde.collab.auth.application.port.in.BackchannelLogoutUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.BackchannelLogoutUseCase.BackchannelLogout;
import com.schippernaasttilde.collab.auth.application.port.in.LogoutUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.LogoutUseCase.Logout;
import com.schippernaasttilde.collab.auth.application.port.in.QuerySessions;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase.Profile;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase.RefreshSession;
import com.schippernaasttilde.collab.auth.application.port.in.RevokeSessionUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.RevokeSessionUseCase.RevokeSession;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.contracts.auth.api.SessionsApi;
import com.schippernaasttilde.contracts.auth.model.AccessToken;
import com.schippernaasttilde.contracts.auth.model.LoggedOut;
import com.schippernaasttilde.contracts.auth.model.Session;
import com.schippernaasttilde.contracts.auth.model.SessionList;
import com.schippernaasttilde.contracts.auth.model.SignedInUser;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.context.annotation.Profile("app")
class SessionsController implements SessionsApi {

  private final RefreshSessionUseCase refreshSession;
  private final LogoutUseCase logout;
  private final BackchannelLogoutUseCase backchannelLogout;
  private final RevokeSessionUseCase revokeSession;
  private final QuerySessions sessions;
  private final HttpServletResponse response;
  private final MeterRegistry meters;

  SessionsController(
      RefreshSessionUseCase refreshSession,
      LogoutUseCase logout,
      BackchannelLogoutUseCase backchannelLogout,
      RevokeSessionUseCase revokeSession,
      QuerySessions sessions,
      HttpServletResponse response,
      MeterRegistry meters) {
    this.refreshSession = refreshSession;
    this.logout = logout;
    this.backchannelLogout = backchannelLogout;
    this.revokeSession = revokeSession;
    this.sessions = sessions;
    this.response = response;
    this.meters = meters;
  }

  @Override
  public ResponseEntity<AccessToken> refreshSession(String requestedWith, String token) {
    requireOwnPage(requestedWith);
    var refreshed =
        valid(RefreshSession.validateThenCreate(token), new SessionInvalid())
            .flatMap(refreshSession::handle)
            .getOrElseThrow(this::refreshFailed);
    count("SUCCESS");
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, AuthCookies.refresh(refreshed.refreshToken()).toString())
        .body(
            new AccessToken(
                refreshed.accessToken(), refreshed.expiresAt(), toUser(refreshed.user())));
  }

  private ErrorResponseException refreshFailed(AuthFailure error) {
    count(AuthProblems.code(error));
    if (error instanceof SessionRevoked) {
      meters.counter("auth.refresh.reuse.detected").increment();
    }
    response.addHeader(HttpHeaders.SET_COOKIE, AuthCookies.clearRefresh().toString());
    return AuthProblems.exception(error);
  }

  @Override
  public ResponseEntity<LoggedOut> logout(String requestedWith, String token) {
    requireOwnPage(requestedWith);
    var endSessionUrl = logout.handle(new Logout(token)).map(URI::toString).orElse(null);
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, AuthCookies.clearRefresh().toString())
        .body(new LoggedOut(endSessionUrl));
  }

  @Override
  public ResponseEntity<Void> backchannelLogout(String logoutToken) {
    valid(BackchannelLogout.validateThenCreate(logoutToken), new InvalidLogoutToken())
        .flatMap(backchannelLogout::handle)
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<SessionList> listSessions() {
    var user = CurrentUser.get();
    return ResponseEntity.ok(
        new SessionList(
            sessions.listSessions(user.id()).stream()
                .map(it ->
                    new Session(
                            it.id(),
                            it.createdAt(),
                            it.lastUsedAt(),
                            it.id().equals(user.sessionId()))
                        .userAgent(it.userAgent()))
                .toList()));
  }

  @Override
  public ResponseEntity<Void> revokeSession(UUID sessionId) {
    revokeSession
        .handle(new RevokeSession(CurrentUser.get().id(), sessionId))
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  /** Another site can send the cookie along in some browsers, but not this header. */
  private static void requireOwnPage(String requestedWith) {
    if (!"collab".equals(requestedWith)) {
      throw new ErrorResponseException(
          HttpStatus.FORBIDDEN, Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED"), null);
    }
  }

  private static SignedInUser toUser(Profile profile) {
    return new SignedInUser(
            profile.id(), profile.displayName(), profile.email(), profile.timezone())
        .avatarAssetId(profile.avatarAssetId());
  }

  private void count(String result) {
    meters.counter("auth.refresh", "result", result).increment();
  }
}
