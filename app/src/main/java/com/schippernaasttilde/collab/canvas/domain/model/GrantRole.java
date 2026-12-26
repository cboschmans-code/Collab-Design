package com.schippernaasttilde.collab.canvas.domain.model;

public enum GrantRole {
  EDITOR,
  VIEWER;

  public AccessLevel access() {
    return this == EDITOR ? AccessLevel.EDIT : AccessLevel.VIEW;
  }
}
