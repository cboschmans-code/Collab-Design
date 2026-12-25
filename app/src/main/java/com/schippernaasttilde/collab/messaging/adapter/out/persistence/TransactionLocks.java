package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** For what does not exist yet, so that there is no row to lock. */
@Component
class TransactionLocks {

  private final JdbcClient jdbc;

  TransactionLocks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Until the transaction ends, others with the same name wait. */
  void acquire(String name) {
    jdbc.sql("select 1 from pg_advisory_xact_lock(hashtextextended(:name, 0))")
        .param("name", name)
        .query(Integer.class)
        .single();
  }
}
