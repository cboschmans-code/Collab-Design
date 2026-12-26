package com.schippernaasttilde.collab.canvas.domain.model;

/** What someone may do with a document, from least to most. */
public enum AccessLevel {
  NONE,
  VIEW,
  EDIT;

  public AccessLevel or(AccessLevel other) {
    return compareTo(other) >= 0 ? this : other;
  }
}
