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
 * Runs a Spring test against PostgreSQL in Docker. Redis, Kafka, storage and Keycloak get addresses
 * nobody listens on: the clients connect lazily, so a test that needs them has to add its own
 * container.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(PostgresTest.Containers.class)
@TestPropertySource(
    properties = {
      "REDIS_SENTINELS=localhost:1",
      "REDIS_MASTER=test",
      "KAFKA_BOOTSTRAP=localhost:1",
      "SCHEMA_REGISTRY_URL=http://localhost:1",
      "S3_ENDPOINT=http://localhost:1",
      "S3_REGION=us-east-1",
      "S3_ACCESS_KEY=test",
      "S3_SECRET_KEY=test-secret",
      // Tests are faster than people.
      "API_REQUEST_RATE=10000",
      "API_REQUEST_BURST=10000",
      "WORKER_TMP_DIR=build/tmp/worker",
      "COLLAB_PUBLIC_URL=http://localhost:8000",
      "JWT_SIGNING_KEYS=src/test/resources/jwt-signing-keys.json",
      "SESSION_ENCRYPTION_KEY=dGVzdC1vbmx5LWtleS13aXRoLTMyLWJ5dGVzLWxvbmc=",
      "VAPID_PUBLIC_KEY=BIjDfQyWx0SHZE4-ZyD2fL_IWK22ZJ_00AkJfs9snX3Vcl-TwMuXYln9Puzar1F7u2XUM4YP4mRVQJXdnHvX27k",
      "VAPID_PRIVATE_KEY=acm3N0-fWLXavBsY7EoxYkmfM7RXeQ_4d71XV4dS9RA",
      "VAPID_SUBJECT=mailto:test@example.com",
      "OIDC_ISSUER=http://localhost:1/realms/collab-test",
      "OIDC_CLIENT_ID=collab",
      "OIDC_CLIENT_SECRET=collab-test-secret",
      "SYNC_CLIENT_ID=canvas-sync",
      // Argon2 hash of collab-dev-secret.
      "SYNC_CLIENT_SECRET_HASH=$argon2id$v=19$m=16384,t=2,p=1$9of9n0+q8qJSBSKjJBb3ig$8dtwoOKiLNKeI/W9yl+k+ufec8LwrPcgfjgQN1u8qfs"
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
