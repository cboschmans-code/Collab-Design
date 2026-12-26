package com.schippernaasttilde.collab.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Refills so slowly that a test can count. */
@SpringBootTest
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
class RequestLimitTests {

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  /** The properties of {@link PostgresTest} win from those of {@code @SpringBootTest}. */
  @DynamicPropertySource
  static void limits(DynamicPropertyRegistry registry) {
    registry.add("API_REQUEST_RATE", () -> 1);
    registry.add("API_REQUEST_BURST", () -> 10);
  }

  @Autowired MockMvcTester mvc;
  @Autowired TokenSigner signer;

  @Test
  void limitsAllCallsOfAUserTogether() {
    var ada = tokenOf(UUID.randomUUID());
    waitForRedis();

    var statuses =
        IntStream.range(0, 30)
            .mapToObj(it -> call(ada, it % 2 == 0 ? "/api/v1/workspaces" : "/api/v1/nothing"))
            .map(it -> it.getResponse().getStatus())
            .toList();
    assertThat(statuses.subList(0, 10)).doesNotContain(429);
    // It may refill a little while the test runs.
    assertThat(statuses.stream().filter(it -> it != 429)).hasSizeBetween(10, 15);

    var refused = refusedCall(ada);
    assertThat(refused).bodyJson().extractingPath("$.code").isEqualTo("RATE_LIMITED");
    assertThat(refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("1");

    assertThat(call(tokenOf(UUID.randomUUID()), "/api/v1/workspaces")).hasStatus(200);
    for (int i = 0; i < 30; i++) {
      assertThat(mvc.get().uri("/api/v1/auth/.well-known/jwks.json")).hasStatus(200);
      assertThat(mvc.get().uri("/api/v1/workspaces")).hasStatus(401);
    }
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() -> assertThat(call(ada, "/api/v1/workspaces")).hasStatus(200));
  }

  @Test
  void hardlyWaitsForARedisThatHangs() throws Exception {
    waitForRedis();
    var grace = tokenOf(UUID.randomUUID());
    var docker = redis.getDockerClient();
    docker.pauseContainerCmd(redis.getContainerId()).exec();
    try (var people = Executors.newVirtualThreadPerTaskExecutor()) {
      var start = System.nanoTime();
      var calls =
          IntStream.range(0, 60)
              .mapToObj(it -> people.submit(() -> call(grace, "/api/v1/workspaces")))
              .toList();
      for (var it : calls) {
        assertThat(it.get()).hasStatus(200);
      }
      for (int i = 0; i < 60; i++) {
        assertThat(call(grace, "/api/v1/workspaces")).hasStatus(200);
      }
      // Once a second for everyone who was there when it stopped, and nothing after that.
      assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
    } finally {
      docker.unpauseContainerCmd(redis.getContainerId()).exec();
    }
    waitForRedis();
  }

  /** Until someone who calls too often is refused. */
  private void waitForRedis() {
    var someone = tokenOf(UUID.randomUUID());
    await().atMost(Duration.ofSeconds(20)).until(() -> refusedCall(someone) != null);
  }

  private MvcTestResult refusedCall(String token) {
    for (int i = 0; i < 30; i++) {
      var answer = call(token, "/api/v1/workspaces");
      if (answer.getResponse().getStatus() == 429) {
        return answer;
      }
    }
    return null;
  }

  private MvcTestResult call(String token, String path) {
    return mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, token).exchange();
  }

  private String tokenOf(UUID user) {
    return "Bearer "
        + signer
            .accessToken(new UserId(user), new SessionId(UUID.randomUUID()), "Test", Map.of())
            .value();
  }
}
