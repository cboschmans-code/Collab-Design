package com.schippernaasttilde.collab.messaging.domain.model;

/** The role in the workspace, as the auth module knows it. */
public enum WorkspaceRole {
  OWNER,
  ADMIN,
  MEMBER,
  GUEST;

  public boolean isAdmin() {
    return this == OWNER || this == ADMIN;
  }
}
