package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.IssueServiceToken;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.SignInError.InvalidClient;
import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.contracts.auth.api.TokensApi;
import com.schippernaasttilde.contracts.auth.model.ServiceToken;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.authentication.www.BasicAuthenticationConverter;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class TokensController implements TokensApi {

  private final IssueServiceToken tokens;
  private final HttpServletRequest request;
  private final BasicAuthenticationConverter basicAuthentication =
      new BasicAuthenticationConverter();

  TokensController(IssueServiceToken tokens, HttpServletRequest request) {
    this.tokens = tokens;
    this.request = request;
  }

  @Override
  public ResponseEntity<ServiceToken> issueServiceToken(String grantType) {
    if (!"client_credentials".equals(grantType)) {
      throw new ErrorResponseException(
          HttpStatus.BAD_REQUEST,
          Problems.of(HttpStatus.BAD_REQUEST, "UNSUPPORTED_GRANT_TYPE"),
          null);
    }
    var token = issue();
    return ResponseEntity.ok(
        new ServiceToken(token.value(), "Bearer", (int) token.timeToLive().toSeconds()));
  }

  private IssueServiceToken.ServiceToken issue() {
    try {
      var credentials = basicAuthentication.convert(request);
      if (credentials != null) {
        return tokens
            .issue(credentials.getName(), String.valueOf(credentials.getCredentials()))
            .getOrElseThrow(AuthProblems::exception);
      }
    } catch (BadCredentialsException e) {
      // Not a valid header, so the same answer as for a wrong secret.
    }
    throw AuthProblems.exception(new InvalidClient());
  }

  @Override
  public ResponseEntity<Map<String, Object>> getSigningKeys() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic())
        .body(tokens.publicKeys());
  }
}
