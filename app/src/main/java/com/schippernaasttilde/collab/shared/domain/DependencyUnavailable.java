package com.schippernaasttilde.collab.shared.domain;

/** Something this app depends on does not answer. Becomes a 503, so the caller can try again. */
public class DependencyUnavailable extends RuntimeException {
  public DependencyUnavailable(String dependency, Throwable cause) {
    super(dependency + " is unavailable", cause);
  }
}
