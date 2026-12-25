package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.schippernaasttilde.collab.PostgresTest;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Redis and Keycloak are down here, so these also show what does not need them. */
@SpringBootTest
@AutoConfigureMockMvc
@PostgresTest
class TokenTests {

  /** Exists for nobody, so a caller who gets past security sees a 404. */
  private static final String USER_PATH = "/api/v1/nothing-here";

  private static final String INTERNAL_PATH = "/internal/nothing-here";

  @Autowired MockMvcTester mvc;

  @Test
  void acceptsATokenOfTheActiveAndOfARetiredKey() throws Exception {
    assertThat(call(USER_PATH, token("test-active", it -> it)))
        .hasStatus(404)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("NOT_FOUND");
    assertThat(call(USER_PATH, token("test-retired", it -> it))).hasStatus(404);
  }

  @Test
  void refusesTokensThatAreNotValid() throws Exception {
    var past = Date.from(Instant.now().minusSeconds(120));
    var stranger = new ECKeyGenerator(Curve.P_256).keyID("test-active").generate();

    assertThat(call(USER_PATH, token("test-active", it -> it.expirationTime(past)))).hasStatus(401);
    assertThat(call(USER_PATH, token("test-active", it -> it.expirationTime(null)))).hasStatus(401);
    assertThat(call(USER_PATH, token("test-active", it -> it.audience("other")))).hasStatus(401);
    assertThat(call(USER_PATH, token("test-active", it -> it.issuer("other")))).hasStatus(401);
    assertThat(call(USER_PATH, token(stranger, it -> it)))
        .hasStatus(401)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("UNAUTHENTICATED");
  }

  @Test
  void givesCanvasSyncATokenForTheInternalApiOnly() throws Exception {
    var answer = serviceToken("canvas-sync", "collab-dev-secret").exchange();
    assertThat(answer).hasStatusOk();
    var body = answer.getResponse().getContentAsString();
    assertThat((int) JsonPath.read(body, "$.expires_in")).isEqualTo(300);
    String token = JsonPath.read(body, "$.access_token");
    assertThat(SignedJWT.parse(token).getJWTClaimsSet().getSubject()).isEqualTo("svc:canvas-sync");

    assertThat(call(INTERNAL_PATH, token)).hasStatus(404);
    assertThat(call(USER_PATH, token)).hasStatus(403);
    assertThat(call(INTERNAL_PATH, token("test-active", it -> it))).hasStatus(403);
  }

  @Test
  void refusesOtherServiceClients() {
    assertThat(serviceToken("canvas-sync", "wrong"))
        .hasStatus(401)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("INVALID_CLIENT");
    assertThat(serviceToken("someone", "collab-dev-secret")).hasStatus(401);
    assertThat(
            mvc.post()
                .uri("/api/v1/auth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials"))
        .hasStatus(401);
  }

  @Test
  void publishesOnlyThePublicHalfOfTheKeys() throws Exception {
    var answer = mvc.get().uri("/api/v1/auth/.well-known/jwks.json").exchange();

    assertThat(answer).hasStatusOk();
    var keys = JWKSet.parse(answer.getResponse().getContentAsString()).getKeys();
    assertThat(keys).extracting(it -> it.getKeyID()).contains("test-active", "test-retired");
    assertThat(keys).noneMatch(it -> it.isPrivate());
  }

  @Test
  void answers503WhileRedisOrKeycloakIsDown() {
    assertThat(
            mvc.post()
                .uri("/api/v1/auth/refresh")
                .header("X-Requested-With", "collab")
                .cookie(new jakarta.servlet.http.Cookie("collab_refresh", "x")))
        .hasStatus(503)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("UNAVAILABLE");
    assertThat(mvc.get().uri("/api/v1/auth/login")).hasStatus(503).bodyText().contains("Try again");
  }

  private MockMvcTester.MockMvcRequestBuilder serviceToken(String clientId, String secret) {
    return mvc.post()
        .uri("/api/v1/auth/token")
        .headers(it -> it.setBasicAuth(clientId, secret))
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .param("grant_type", "client_credentials");
  }

  private MvcTestResult call(String path, String token) {
    return mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
  }

  private static String token(String keyId, UnaryOperator<JWTClaimsSet.Builder> change)
      throws Exception {
    var keys = JWKSet.load(Path.of("src/test/resources/jwt-signing-keys.json").toFile());
    return token(keys.getKeyByKeyId(keyId).toECKey(), change);
  }

  private static String token(ECKey key, UnaryOperator<JWTClaimsSet.Builder> change)
      throws Exception {
    var claims =
        new JWTClaimsSet.Builder()
            .issuer("http://localhost:8000/api/v1/auth")
            .audience("collab")
            .subject(UUID.randomUUID().toString())
            .claim("sid", UUID.randomUUID().toString())
            .claim("name", "Ada")
            .claim("ws", Map.of())
            .issueTime(new Date())
            .expirationTime(Date.from(Instant.now().plusSeconds(600)));
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(),
            change.apply(claims).build());
    jwt.sign(new ECDSASigner(key));
    return jwt.serialize();
  }
}
