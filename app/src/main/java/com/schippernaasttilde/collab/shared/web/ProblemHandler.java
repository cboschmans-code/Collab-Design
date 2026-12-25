package com.schippernaasttilde.collab.shared.web;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import jakarta.validation.ConstraintViolationException;
import java.sql.SQLException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Gives the errors that Spring reports itself a {@code code} too. */
@RestControllerAdvice
class ProblemHandler extends ResponseEntityExceptionHandler {

  /** PostgreSQL's code for a duplicate key. */
  private static final String UNIQUE_VIOLATION = "23505";

  /** PostgreSQL, Redis or another service does not answer. */
  @ExceptionHandler({
    DependencyUnavailable.class,
    DataAccessResourceFailureException.class,
    QueryTimeoutException.class
  })
  ProblemDetail unavailable(Exception e) {
    logger.warn("Answered 503: " + e);
    return Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "UNAVAILABLE");
  }

  /** Someone else changed the same thing at the same moment. */
  @ExceptionHandler
  ProblemDetail conflict(OptimisticLockingFailureException e) {
    return Problems.of(HttpStatus.CONFLICT, "CONFLICT");
  }

  /** Someone else created the same thing at the same moment. Any other violation is our bug. */
  @ExceptionHandler
  ProblemDetail conflict(DataIntegrityViolationException e) {
    if (e.getMostSpecificCause() instanceof SQLException cause
        && UNIQUE_VIOLATION.equals(cause.getSQLState())) {
      return Problems.of(HttpStatus.CONFLICT, "CONFLICT");
    }
    logger.error("Broke a database constraint", e);
    return Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR");
  }

  /** A parameter outside the limits in the OpenAPI spec. */
  @ExceptionHandler
  ProblemDetail invalid(ConstraintViolationException e) {
    return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
  }

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (body instanceof ProblemDetail problem
        && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
      problem.setProperty("code", code(status));
    }
    return super.createResponseEntity(body, headers, status, request);
  }

  private static String code(HttpStatusCode status) {
    if (status.isSameCodeAs(HttpStatus.BAD_REQUEST)) {
      return "INVALID_REQUEST";
    }
    var known = HttpStatus.resolve(status.value());
    return known == null ? "ERROR" : known.name();
  }
}
