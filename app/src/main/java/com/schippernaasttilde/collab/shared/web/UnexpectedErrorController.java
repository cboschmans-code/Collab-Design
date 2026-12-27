package com.schippernaasttilde.collab.shared.web;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Answers what nothing else handled: bugs, a full memory, and requests that the server or a filter
 * refused. The server sends those on to {@code /error}, and has logged the exception by then. The
 * answer says nothing about the cause.
 */
@RestController
class UnexpectedErrorController implements ErrorController {

  @RequestMapping("/error")
  ProblemDetail answer(HttpServletRequest request) {
    if (request.getDispatcherType() != DispatcherType.ERROR) {
      return Problems.of(HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
    var status =
        request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code
            ? HttpStatus.resolve(code)
            : null;
    if (status == null) {
      status = HttpStatus.INTERNAL_SERVER_ERROR;
    }
    var problem = Problems.of(status, ProblemHandler.code(status));
    // Otherwise Spring fills in /error.
    if (request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI) instanceof String path) {
      problem.setInstance(instance(path));
    }
    return problem;
  }

  /** The server also sends on requests that it refused for their path. */
  private static URI instance(String path) {
    try {
      return URI.create(path);
    } catch (IllegalArgumentException e) {
      return URI.create("about:blank");
    }
  }
}
