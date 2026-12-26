package com.schippernaasttilde.collab.auth.adapter.out.keycloak;

import com.nimbusds.common.contenttype.ContentType;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.AuthorizationGrant;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.token.RefreshToken;
import com.nimbusds.openid.connect.sdk.AuthenticationRequest;
import com.nimbusds.openid.connect.sdk.Nonce;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponseParser;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import com.nimbusds.openid.connect.sdk.token.OIDCTokens;
import com.nimbusds.openid.connect.sdk.validators.IDTokenValidator;
import com.nimbusds.openid.connect.sdk.validators.LogoutTokenValidator;
import com.schippernaasttilde.collab.auth.application.port.out.IdentityProvider;
import com.schippernaasttilde.collab.auth.config.AuthProperties;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Reads Keycloak's endpoints on first use, so the app starts without Keycloak. */
@Component
@Profile("app")
class KeycloakIdentityProvider implements IdentityProvider {

  private static final Logger LOG = LoggerFactory.getLogger(KeycloakIdentityProvider.class);
  private static final int TIMEOUT_MS = 3_000;
  private static final Set<JWSAlgorithm> ALGORITHMS =
      Set.of(JWSAlgorithm.RS256, JWSAlgorithm.PS256, JWSAlgorithm.ES256);

  /** What the discovery document of the realm leads to. */
  private record Realm(
      OIDCProviderMetadata metadata,
      IDTokenValidator idTokens,
      LogoutTokenValidator logoutTokens) {}

  private final Issuer issuer;
  private final ClientID clientId;
  private final ClientSecretBasic credentials;
  private final URI publicUrl;
  private final URI callback;
  private final MeterRegistry meters;
  private final CircuitBreaker circuitBreaker =
      CircuitBreaker.of(
          "keycloak",
          CircuitBreakerConfig.custom()
              .slidingWindowSize(20)
              .minimumNumberOfCalls(5)
              .waitDurationInOpenState(Duration.ofSeconds(15))
              .build());
  private volatile Realm realm;

  KeycloakIdentityProvider(AuthProperties properties, MeterRegistry meters) {
    issuer = new Issuer(properties.oidc().issuer());
    clientId = new ClientID(properties.oidc().clientId());
    credentials = new ClientSecretBasic(clientId, new Secret(properties.oidc().clientSecret()));
    publicUrl = properties.publicUrl();
    callback = URI.create(publicUrl + "/api/v1/auth/callback");
    this.meters = meters;
  }

  @Override
  public URI authorizeUrl(String state, String nonce, String codeVerifier) {
    return new AuthenticationRequest.Builder(
            ResponseType.CODE, new Scope("openid", "profile", "email"), clientId, callback)
        .endpointURI(realm().metadata().getAuthorizationEndpointURI())
        .state(new State(state))
        .nonce(new Nonce(nonce))
        .codeChallenge(new CodeVerifier(codeVerifier), CodeChallengeMethod.S256)
        .build()
        .toURI();
  }

  @Override
  public Optional<Identity> exchangeCode(String code, String nonce, String codeVerifier) {
    var grant =
        new AuthorizationCodeGrant(
            new AuthorizationCode(code), callback, new CodeVerifier(codeVerifier));
    var known = realm();
    return call("exchange-code", () -> requestTokens(known, grant))
        .flatMap(
            tokens -> call("validate-id-token", () -> identity(known, tokens, new Nonce(nonce))));
  }

  private Optional<Identity> identity(Realm known, OIDCTokens tokens, Nonce nonce)
      throws JOSEException, com.nimbusds.oauth2.sdk.ParseException {
    try {
      var claims = known.idTokens().validate(tokens.getIDToken(), nonce);
      return Optional.of(
          new Identity(
              new IdentityLink(claims.getIssuer().getValue(), claims.getSubject().getValue()),
              claims.getStringClaim("email"),
              Boolean.TRUE.equals(claims.getBooleanClaim("email_verified")),
              displayName(
                  claims.getStringClaim("name"), claims.getStringClaim("preferred_username")),
              claims.getStringClaim("sid"),
              tokens.getRefreshToken().getValue()));
    } catch (BadJOSEException e) {
      LOG.warn("Keycloak sent an ID token that is not valid: {}", e.getMessage());
      return Optional.empty();
    }
  }

  private static String displayName(String name, String username) {
    return name == null || name.isBlank() ? username : name;
  }

  @Override
  public Optional<String> refresh(String refreshToken) {
    var grant = new RefreshTokenGrant(new RefreshToken(refreshToken));
    var known = realm();
    return call("refresh", () -> twice(() -> requestTokens(known, grant)))
        .map(OIDCTokens::getRefreshToken)
        .map(RefreshToken::getValue);
  }

  @Override
  public void endSession(String refreshToken) {
    var known = realm();
    call("end-session", () -> twice(() -> requestLogout(known, refreshToken)));
  }

  /** Keycloak's own way, which needs no browser. */
  private Void requestLogout(Realm known, String refreshToken) throws IOException {
    var endpoint = known.metadata().getEndSessionEndpointURI();
    var request = new HTTPRequest(HTTPRequest.Method.POST, endpoint);
    request.setEntityContentType(ContentType.APPLICATION_URLENCODED);
    request.setAuthorization(credentials.toHTTPAuthorizationHeader());
    request.setBody("refresh_token=" + encode(refreshToken));
    request.setConnectTimeout(TIMEOUT_MS);
    request.setReadTimeout(TIMEOUT_MS);
    var response = request.send();
    // A 400 is about a token whose session is over.
    if (!response.indicatesSuccess() && response.getStatusCode() != 400) {
      throw new IOException("Keycloak answered " + response.getStatusCode());
    }
    return null;
  }

  @Override
  public Optional<String> validateLogoutToken(String logoutToken) {
    JWT token;
    try {
      token = JWTParser.parse(logoutToken);
    } catch (ParseException e) {
      return Optional.empty();
    }
    var known = realm();
    return call(
        "validate-logout-token",
        () -> {
          try {
            var session = known.logoutTokens().validate(token).getSessionID();
            return Optional.ofNullable(session).map(it -> it.getValue());
          } catch (BadJOSEException e) {
            LOG.warn("Received a logout token that is not valid: {}", e.getMessage());
            return Optional.empty();
          }
        });
  }

  @Override
  public URI endSessionUrl() {
    return URI.create(
        realm().metadata().getEndSessionEndpointURI()
            + "?client_id="
            + encode(clientId.getValue())
            + "&post_logout_redirect_uri="
            + encode(publicUrl + "/"));
  }

  /** Empty when Keycloak refuses the code or token. Everything else unexpected is an exception. */
  private Optional<OIDCTokens> requestTokens(Realm known, AuthorizationGrant grant)
      throws IOException, com.nimbusds.oauth2.sdk.ParseException {
    var request =
        new TokenRequest.Builder(known.metadata().getTokenEndpointURI(), credentials, grant)
            .build()
            .toHTTPRequest();
    request.setConnectTimeout(TIMEOUT_MS);
    request.setReadTimeout(TIMEOUT_MS);
    var response = OIDCTokenResponseParser.parse(request.send());
    if (response.indicatesSuccess()) {
      var tokens = response.toSuccessResponse().getTokens().toOIDCTokens();
      if (tokens.getRefreshToken() == null) {
        throw new IOException("Keycloak sent no refresh token");
      }
      return Optional.of(tokens);
    }
    var error = response.toErrorResponse().getErrorObject();
    if (OAuth2Error.INVALID_GRANT.equals(error)) {
      return Optional.empty();
    }
    throw new IOException("Keycloak answered " + error.getHTTPStatusCode() + " " + error.getCode());
  }

  private Realm realm() {
    var known = realm;
    if (known == null) {
      known = call("discover", this::discover);
      realm = known;
    }
    return known;
  }

  private Realm discover() throws Exception {
    var metadata = twice(() -> OIDCProviderMetadata.resolve(issuer, TIMEOUT_MS, TIMEOUT_MS));
    JWKSource<SecurityContext> keys =
        JWKSourceBuilder.<SecurityContext>create(
                metadata.getJWKSetURI().toURL(),
                new DefaultResourceRetriever(TIMEOUT_MS, TIMEOUT_MS))
            .retrying(true)
            .build();
    var selector = new JWSVerificationKeySelector<>(ALGORITHMS, keys);
    return new Realm(
        metadata,
        new IDTokenValidator(issuer, clientId, selector, null),
        new LogoutTokenValidator(issuer, clientId, true, selector, null));
  }

  private static <T> T twice(Callable<T> action) throws Exception {
    try {
      return action.call();
    } catch (IOException e) {
      return action.call();
    }
  }

  private <T> T call(String operation, Callable<T> action) {
    var timer = Timer.start(meters);
    var result = "error";
    try {
      var value = circuitBreaker.executeCallable(action);
      result = "success";
      return value;
    } catch (Exception e) {
      throw new DependencyUnavailable("Keycloak", e);
    } finally {
      timer.stop(meters.timer("auth.keycloak.request", "operation", operation, "result", result));
    }
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
