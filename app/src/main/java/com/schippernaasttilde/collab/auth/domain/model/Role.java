package com.schippernaasttilde.collab.auth.domain.model;

/** What a member may do in a workspace. The module API has its own copy, WorkspaceRole. */
public enum Role {
  OWNER,
  ADMIN,
  MEMBER,
  GUEST
}
