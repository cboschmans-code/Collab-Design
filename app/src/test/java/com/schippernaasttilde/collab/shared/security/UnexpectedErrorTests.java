package com.schippernaasttilde.collab.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Over real HTTP: only a real server sends a request that fails on to {@code /error}. */
@SpringBootTest(
    classes = UnexpectedErrorTests.Server.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UnexpectedErrorTests {

  @LocalServerPort int port;

  /** Canvas sync tries again after a 5xx only, and browsers sign out after a 401. */
  @ParameterizedTest
  @CsvSource({
    "/api/v1/bug, user",
    "/api/v1/out-of-memory, user",
    "/internal/bug, internal",
    "/internal/out-of-memory, internal",
    "/open/bug,",
  })
  void isAServerErrorForEveryCaller(String path, String token) throws Exception {
    var answer = get(path, token);
    assertThat(answer.statusCode()).isEqualTo(500);
    assertProblem(answer, "INTERNAL_SERVER_ERROR", path);
    assertThat(answer.body()).doesNotContain("secret");
  }

  @Test
  void keepsTheStatusThatTheServerChose() throws Exception {
    var answer = get("/open/unavailable", null);
    assertThat(answer.statusCode()).isEqualTo(503);
    assertProblem(answer, "SERVICE_UNAVAILABLE", "/open/unavailable");
  }

  @ParameterizedTest
  @CsvSource({
    "/api/v1/bug, , 401",
    "/api/v1/bug, internal, 403",
    "/internal/bug, user, 403",
    "/internal/bug, , 401",
    "/error, , 401",
    "/error, user, 404",
    // Refused by the firewall of Spring Security, before any of our rules.
    "/api//v1/bug, user, 400",
  })
  void opensNothingElse(String path, String token, int status) throws Exception {
    assertThat(get(path, token).statusCode()).isEqualTo(status);
  }

  private static void assertProblem(HttpResponse<String> answer, String code, String path) {
    assertThat(answer.headers().firstValue("Content-Type")).contains("application/problem+json");
    var problem = JsonPath.parse(answer.body());
    assertThat(problem.<String>read("$.code")).isEqualTo(code);
    assertThat(problem.<Integer>read("$.status")).isEqualTo(answer.statusCode());
    assertThat(problem.<String>read("$.instance")).isEqualTo(path);
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    // As canvas sync asks for a state: errors come as JSON all the same.
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Accept", "application/octet-stream");
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try (var client = HttpClient.newHttpClient()) {
      return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ImportAutoConfiguration({
    HttpMessageConvertersAutoConfiguration.class,
    JacksonAutoConfiguration.class,
    SecurityFilterAutoConfiguration.class,
    ServletWebSecurityAutoConfiguration.class,
    TomcatServletWebServerAutoConfiguration.class,
    DispatcherServletAutoConfiguration.class,
    WebMvcAutoConfiguration.class,
    ErrorMvcAutoConfiguration.class,
  })
  @ComponentScan("com.schippernaasttilde.collab.shared.web")
  @Import({SecurityConfiguration.class, Failing.class})
  static class Server {

    /** The token is its own scope. */
    @Bean
    JwtDecoder tokens() {
      return token ->
          Jwt.withTokenValue(token)
              .header("alg", "none")
              .claims(it -> it.putAll(Map.of("sub", "test", "scope", token)))
              .build();
    }

    /** Has a chain of its own, like the endpoints to sign in. */
    @Bean
    @Order(1)
    SecurityFilterChain open(HttpSecurity http) {
      return http.securityMatcher("/open/**")
          .authorizeHttpRequests(it -> it.anyRequest().permitAll())
          .build();
    }
  }

  @RestController
  static class Failing {

    @GetMapping({"/api/v1/bug", "/internal/bug", "/open/bug"})
    String bug() {
      throw new IllegalStateException("a secret");
    }

    @GetMapping({"/api/v1/out-of-memory", "/internal/out-of-memory"})
    String outOfMemory() {
      throw new OutOfMemoryError("a secret");
    }

    @GetMapping("/open/unavailable")
    void unavailable(HttpServletResponse response) throws IOException {
      response.sendError(503, "a secret");
    }
  }
}
