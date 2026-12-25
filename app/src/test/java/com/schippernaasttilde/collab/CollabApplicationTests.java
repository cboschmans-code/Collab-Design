package com.schippernaasttilde.collab;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@PostgresTest
class CollabApplicationTests {

  @Test
  void migratesOneSchemaPerModule(@Autowired JdbcClient jdbc) {
    var schemas =
        jdbc.sql("select distinct table_schema from information_schema.tables")
            .query(String.class)
            .list();

    assertThat(schemas).contains("auth", "messaging", "canvas", "assets", "worker", "modulith");
  }

  @Test
  void refusesAnonymousCallsWithProblemDetails(@Autowired MockMvcTester mvc) {
    assertThat(mvc.get().uri("/api/v1/workspaces"))
        .hasStatus(401)
        .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("UNAUTHENTICATED");
  }

  /** Neither Redis nor Kafka is running in this test. */
  @Test
  void staysReadyWithoutRedisAndKafka(@Autowired HealthEndpoint health) {
    assertThat(health.healthForPath("readiness").getStatus()).isEqualTo(Status.UP);
  }
}
