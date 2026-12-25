package com.schippernaasttilde.collab;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Runs a Spring test against PostgreSQL in Docker. Redis and Kafka get addresses nobody listens on:
 * both clients connect lazily, so a test that needs them has to add its own container.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(PostgresTest.Containers.class)
@TestPropertySource(
    properties = {
      "REDIS_SENTINELS=localhost:1",
      "REDIS_MASTER=test",
      "KAFKA_BOOTSTRAP=localhost:1",
      "SCHEMA_REGISTRY_URL=http://localhost:1"
    })
public @interface PostgresTest {

  @TestConfiguration(proxyBeanMethods = false)
  class Containers {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17.12");
    }
  }
}
