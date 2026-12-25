package com.schippernaasttilde.collab.shared.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/** RFC 9457 problem details with the {@code code} extension every error response carries. */
public final class Problems {

  private Problems() {}

  public static ProblemDetail of(HttpStatus status, String code) {
    var problem = ProblemDetail.forStatus(status);
    problem.setProperty("code", code);
    return problem;
  }
}
