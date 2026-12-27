package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.ChannelId;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.service.AccessResolver;
import io.vavr.control.Either;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Finds a document for someone, together with what they may do with it. */
@Service
public class DocumentGate {

  /**
   * @param role null for someone outside the workspace
   */
  public record Access(
      CanvasDocument document, UserId user, WorkspaceRole role, AccessLevel level) {

    boolean canShare() {
      return AccessResolver.canShare(document, user, role, level);
    }

    boolean canManage() {
      return AccessResolver.canManage(document, user, role);
    }
  }

  private final DocumentRepository documents;
  private final Workspaces workspaces;
  private final ChannelMembership channels;

  public DocumentGate(
      DocumentRepository documents, Workspaces workspaces, ChannelMembership channels) {
    this.documents = documents;
    this.workspaces = workspaces;
    this.channels = channels;
  }

  Either<CanvasError, Access> viewable(UUID userId, UUID documentId) {
    return find(userId, documents.findById(new DocumentId(documentId)))
        .filter(it -> it.level() != AccessLevel.NONE)
        .<Either<CanvasError, Access>>map(Either::right)
        .orElseGet(() -> notFound(documentId));
  }

  Either<CanvasError, Access> lockForEditing(UUID userId, UUID documentId) {
    return lock(userId, documentId)
        .filterOrElse(it -> it.level() == AccessLevel.EDIT, DocumentGate::refused);
  }

  Either<CanvasError, Access> lockForSharing(UUID userId, UUID documentId) {
    return lock(userId, documentId).filterOrElse(Access::canShare, DocumentGate::refused);
  }

  /** Workspace admins can manage documents that they cannot open. */
  Either<CanvasError, Access> lockForManaging(UUID userId, UUID documentId) {
    return lock(userId, documentId).filterOrElse(Access::canManage, DocumentGate::refused);
  }

  private Either<CanvasError, Access> lock(UUID userId, UUID documentId) {
    return find(userId, documents.findAndLock(new DocumentId(documentId)))
        .<Either<CanvasError, Access>>map(Either::right)
        .orElseGet(() -> notFound(documentId));
  }

  private Optional<Access> find(UUID userId, Optional<CanvasDocument> found) {
    var user = new UserId(userId);
    return found
        .filter(it -> !it.isDeleted())
        .map(it -> {
          var role = workspaces.roleOf(user, it.workspaceId()).orElse(null);
          return new Access(it, user, role, level(it, user, role));
        });
  }

  AccessLevel level(CanvasDocument document, UserId user, WorkspaceRole role) {
    var needsChannels =
        role != null
            && role != WorkspaceRole.GUEST
            && document.grants().stream().anyMatch(it -> it.subject().isChannel());
    Set<ChannelId> joined =
        needsChannels
            ? channels.joinedBy(user.value()).stream()
                .map(ChannelId::new)
                .collect(Collectors.toSet())
            : Set.of();
    return AccessResolver.resolve(document, user, role, joined);
  }

  /** Not that they may not do this, when they should not even know that it exists. */
  private static CanvasError refused(Access access) {
    return access.level() == AccessLevel.NONE
        ? new DocumentNotFound(access.document().id())
        : new NotPermitted();
  }

  private static Either<CanvasError, Access> notFound(UUID documentId) {
    return Either.left(new DocumentNotFound(new DocumentId(documentId)));
  }
}
