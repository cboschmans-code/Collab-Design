package com.schippernaasttilde.collab;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The outbox is off because it needs its tables, and nothing creates them in this test. */
@SpringBootTest(properties = {"COLLAB_ROLE=worker", "namastack.outbox.enabled=false"})
@PostgresTest
class WorkerRoleTests {

  @Test
  void leavesMigrationsToTheAppRole(@Autowired JdbcClient jdbc) {
    var migrated =
        jdbc.sql("select count(*) from information_schema.schemata where schema_name = 'auth'")
            .query(Integer.class)
            .single();

    assertThat(migrated).isZero();
  }
}
