package com.schippernaasttilde.collab.shared.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schippernaasttilde.collab.PostgresTest;
import io.vavr.control.Either;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Repeats the experiment from the Vavr ADR on the Spring Boot version we run. */
@SpringBootTest
@PostgresTest
@Import(UseCaseTransactionTests.Writer.class)
class UseCaseTransactionTests {

  sealed interface TestError {
    record Refused() implements TestError {}
  }

  static class Writer {

    private final JdbcClient jdbc;

    Writer(JdbcClient jdbc) {
      this.jdbc = jdbc;
    }

    @UseCaseTransaction
    public Either<TestError, Void> insertThen(Either<TestError, Void> result) {
      insert();
      return result;
    }

    @UseCaseTransaction
    public Either<TestError, Void> insertThenThrow() {
      insert();
      throw new IllegalStateException("bug");
    }

    @UseCaseTransaction
    void insertOnly() {
      insert();
    }

    @UseCaseTransaction
    void insertOnlyThenThrow() {
      insert();
      throw new IllegalStateException("bug");
    }

    @UseCaseTransaction(readOnly = true)
    boolean isReadOnly() {
      return TransactionSynchronizationManager.isActualTransactionActive()
          && TransactionSynchronizationManager.isCurrentTransactionReadOnly();
    }

    private void insert() {
      assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
      jdbc.sql("insert into use_case_probe values (1)").update();
    }
  }

  @Autowired JdbcClient jdbc;
  @Autowired Writer writer;

  @BeforeEach
  void emptyTable() {
    jdbc.sql("create table if not exists use_case_probe (id int)").update();
    jdbc.sql("truncate use_case_probe").update();
  }

  @Test
  void rightCommits() {
    writer.insertThen(Either.right(null));

    assertThat(rows()).isEqualTo(1);
  }

  @Test
  void leftRollsBack() {
    var result = writer.insertThen(Either.left(new TestError.Refused()));

    assertThat(result.isLeft()).isTrue();
    assertThat(rows()).isZero();
    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
  }

  @Test
  void exceptionRollsBack() {
    assertThatThrownBy(writer::insertThenThrow).isInstanceOf(IllegalStateException.class);

    assertThat(rows()).isZero();
  }

  /** The method is not public, which the interceptor would skip by default. */
  @Test
  void methodWithoutEitherCommits() {
    writer.insertOnly();

    assertThat(rows()).isEqualTo(1);
  }

  @Test
  void methodWithoutEitherRollsBackOnAnException() {
    assertThatThrownBy(writer::insertOnlyThenThrow).isInstanceOf(IllegalStateException.class);

    assertThat(rows()).isZero();
  }

  @Test
  void readOnlyIsPassedOn() {
    assertThat(writer.isReadOnly()).isTrue();
  }

  private int rows() {
    return jdbc.sql("select count(*) from use_case_probe").query(Integer.class).single();
  }
}
