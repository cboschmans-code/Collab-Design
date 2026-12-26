package com.schippernaasttilde.collab.canvas.domain.service;

import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.ChannelId;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import java.util.Set;

/** Combines everything that can give someone access to a document. */
public final class AccessResolver {

  private AccessResolver() {}

  /**
   * @param role null for someone outside the workspace
   * @param joined the channels that the user is in
   */
  public static AccessLevel resolve(
      CanvasDocument document, UserId user, WorkspaceRole role, Set<ChannelId> joined) {
    if (role == null || document.isDeleted()) {
      return AccessLevel.NONE;
    }
    if (document.owner().equals(user)) {
      return AccessLevel.EDIT;
    }
    // Workspace owners can look into everything, for compliance.
    var access = role == WorkspaceRole.OWNER ? AccessLevel.VIEW : AccessLevel.NONE;
    for (var grant : document.grants()) {
      if (appliesTo(grant.subject(), user, role, joined)) {
        access = access.or(grant.role().access());
      }
    }
    return access;
  }

  /** Guests only get what is shared with them in person. */
  private static boolean appliesTo(
      GrantSubject subject, UserId user, WorkspaceRole role, Set<ChannelId> joined) {
    return switch (subject.type()) {
      case USER -> subject.id().equals(user.value());
      case CHANNEL -> role != WorkspaceRole.GUEST && joined.contains(new ChannelId(subject.id()));
      case WORKSPACE -> role != WorkspaceRole.GUEST;
    };
  }

  /**
   * Editors too, except guests: those would reach people and channels that they cannot see.
   *
   * @param access what they may do with the document
   */
  public static boolean canShare(
      CanvasDocument document, UserId user, WorkspaceRole role, AccessLevel access) {
    return canManage(document, user, role)
        || (access == AccessLevel.EDIT && role != WorkspaceRole.GUEST);
  }

  /** Also for a document they cannot open, such as one of someone who left. */
  public static boolean canManage(CanvasDocument document, UserId user, WorkspaceRole role) {
    return role != null && (role.isAdmin() || document.owner().equals(user));
  }
}
