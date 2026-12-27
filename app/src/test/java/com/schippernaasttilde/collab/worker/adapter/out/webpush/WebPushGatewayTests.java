package com.schippernaasttilde.collab.worker.adapter.out.webpush;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway.Push;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway.Result;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import com.schippernaasttilde.collab.worker.config.PushProperties;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class WebPushGatewayTests {

  private static final String SECRET = "BTBZMqHH6r4Tts7J_aSIgg";

  private final Push push =
      new Push(UUID.randomUUID(), "New message in #design", "", "/w/acme/c/1", true);
  private HttpServer server;
  private volatile int answer = 201;
  private volatile Headers headers;
  private volatile byte[] body;

  @BeforeEach
  void listen() throws Exception {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          headers = exchange.getRequestHeaders();
          body = exchange.getRequestBody().readAllBytes();
          exchange.getResponseHeaders().add("Location", "/elsewhere");
          exchange.sendResponseHeaders(answer, -1);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  /** Section 5 of RFC 8291. */
  @Test
  void encryptsAsInTheExampleOfTheRfc() throws Exception {
    var sender =
        PushEncryption.publicKey(
            bytes(
                "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
    var privateKey =
        KeyFactory.getInstance("EC")
            .generatePrivate(
                new ECPrivateKeySpec(
                    new java.math.BigInteger(
                        1, bytes("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")),
                    sender.getParams()));

    var encrypted =
        PushEncryption.encrypt(
            "When I grow up, I want to be a watermelon".getBytes(),
            bytes(
                "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"),
            bytes(SECRET),
            new KeyPair(sender, privateKey),
            bytes("DGv6ra1nlYgDCS1FRnbzlw"));

    assertThat(Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted))
        .isEqualTo(
            "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27ml"
                + "mlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPT"
                + "pK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
  }

  @Test
  void sendsWithTheHeadersOfAPushService() throws Exception {
    var ours = keys();
    var gateway = gateway(ours, ours);

    assertThat(gateway.send(browser(point(keys())), push)).isEqualTo(Result.DELIVERED);

    assertThat(headers.getFirst("Content-Encoding")).isEqualTo("aes128gcm");
    assertThat(headers.getFirst("TTL")).isEqualTo("3600");
    assertThat(headers.getFirst("Urgency")).isEqualTo("high");
    assertThat(new String(body)).doesNotContain("design");
    var authorization = headers.getFirst("Authorization");
    assertThat(authorization).startsWith("vapid t=").endsWith(", k=" + point(ours));
    var token =
        SignedJWT.parse(authorization.substring("vapid t=".length(), authorization.indexOf(',')));
    assertThat(token.verify(new ECDSAVerifier((ECPublicKey) ours.getPublic()))).isTrue();
    var claims = token.getJWTClaimsSet();
    assertThat(claims.getAudience())
        .containsExactly("http://localhost:" + server.getAddress().getPort());
    assertThat(claims.getSubject()).isEqualTo("mailto:test@example.com");
    assertThat(claims.getExpirationTime().toInstant())
        .isBefore(Instant.now().plus(Duration.ofHours(24)));
  }

  @Test
  void knowsWhatAnAnswerMeans() throws Exception {
    var ours = keys();
    var gateway = gateway(ours, ours);
    var browser = browser(point(keys()));

    for (var gone : List.of(404, 410)) {
      answer = gone;
      assertThat(gateway.send(browser, push)).isEqualTo(Result.GONE);
    }
    for (var busy : List.of(429, 500, 503)) {
      answer = busy;
      assertThat(gateway.send(browser, push)).isEqualTo(Result.UNAVAILABLE);
    }
    for (var refused : List.of(307, 400, 403, 413)) {
      answer = refused;
      assertThat(gateway.send(browser, push)).as("%s", refused).isEqualTo(Result.REFUSED);
    }
    server.stop(0);
    assertThat(gateway.send(browser, push)).isEqualTo(Result.UNAVAILABLE);
  }

  @Test
  void forgetsABrowserWithImpossibleKeys() throws Exception {
    var ours = keys();
    var notOnTheCurve = new byte[65];
    notOnTheCurve[0] = 4;
    notOnTheCurve[64] = 1;

    var result = gateway(ours, ours).send(browser(base64(notOnTheCurve)), push);

    assertThat(result).isEqualTo(Result.GONE);
    assertThat(body).isNull();
  }

  @Test
  void refusesToStartWithKeysThatAreNotAPair() throws Exception {
    var one = keys();
    var other = keys();
    assertThatThrownBy(() -> gateway(one, other)).hasMessageContaining("not a pair");
  }

  private static WebPushGateway gateway(KeyPair publicKey, KeyPair privateKey) {
    var number = ((ECPrivateKey) privateKey.getPrivate()).getS().toByteArray();
    var fixed = new byte[32];
    int length = Math.min(32, number.length);
    System.arraycopy(number, number.length - length, fixed, 32 - length, length);
    var properties =
        new PushProperties(point(publicKey), base64(fixed), "mailto:test@example.com", List.of());
    return new WebPushGateway(
        new VapidTokens(properties, Clock.systemUTC()), JsonMapper.builder().build());
  }

  private PushSubscriptionRecord browser(String key) {
    return new PushSubscriptionRecord(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "http://localhost:" + server.getAddress().getPort() + "/push/1",
        key,
        SECRET);
  }

  private static KeyPair keys() throws Exception {
    var generator = KeyPairGenerator.getInstance("EC");
    generator.initialize(new ECGenParameterSpec("secp256r1"));
    return generator.generateKeyPair();
  }

  private static String point(KeyPair keys) {
    return base64(PushEncryption.point((ECPublicKey) keys.getPublic()));
  }

  private static String base64(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static byte[] bytes(String base64) {
    return Base64.getUrlDecoder().decode(base64);
  }
}
