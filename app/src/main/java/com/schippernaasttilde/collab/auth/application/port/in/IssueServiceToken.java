package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import io.vavr.control.Either;
import java.time.Duration;
import java.util.Map;

public interface IssueServiceToken {

  Either<AuthError, ServiceToken> issue(String clientId, String clientSecret);

  /** The public signing keys, as a JWK set. */
  Map<String, Object> publicKeys();

  record ServiceToken(String value, Duration timeToLive) {}
}
