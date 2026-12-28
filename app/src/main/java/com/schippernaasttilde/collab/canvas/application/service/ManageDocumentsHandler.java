package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageDocuments;
import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.GuestCannotOwn;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.SubjectNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.WorkspaceNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ManageDocumentsHandler implements ManageDocuments {

  private final DocumentRepository documents;
  private final SnapshotRepository snapshots;
  private final DocumentGate gate;
  private final Workspaces workspaces;
  private final DocumentViews views;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;
  private final AccessCache cache;
  private final AuditTrail audit;
  private final CanvasPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageDocumentsHandler(
      DocumentRepository documents,
      SnapshotRepository snapshots,
      DocumentGate gate,
      Workspaces workspaces,
      DocumentViews views,
      DocumentAnnouncer announcer,
      SyncNotifier sync,
      AccessCache cache,
      AuditTrail audit,
      CanvasPolicy policy,
      IdGenerator ids,
      Clock clock) {
    this.documents = documents;
    this.snapshots = snapshots;
    this.gate = gate;
    this.workspaces = workspaces;
    this.views = views;
    this.announcer = announcer;
    this.sync = sync;
    this.cache = cache;
    this.audit = audit;
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, DocumentView> create(UUID userId, UUID workspaceId, String title) {
    var owner = new UserId(userId);
    var workspace = new WorkspaceId(workspaceId);
    return creator(owner, workspace)
        .flatMap(role ->
            CanvasDocument.validateThenCreate(
                    new DocumentId(ids.next()), workspace, title, owner, clock.instant())
                .toEither()
                .<CanvasError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
                .map(it -> add(it, role)))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, DocumentView> duplicate(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .flatMap(access ->
            creator(access.user(), access.document().workspaceId())
                .map(role -> {
                  var original = access.document();
                  var copy =
                      original.copy(new DocumentId(ids.next()), access.user(), clock.instant());
                  documents.save(copy);
                  if (original.snapshotVersion() > 0) {
                    snapshots.copy(
                        original.id(), original.snapshotVersion(), copy.id(), clock.instant());
                  }
                  return announce(copy, role);
                }))
        .mapLeft(CanvasFailures::of);
  }

  private Either<CanvasError, WorkspaceRole> creator(UserId user, WorkspaceId workspace) {
    return workspaces
        .roleOf(user, workspace)
        .<Either<CanvasError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()))
        .filterOrElse(it -> it != WorkspaceRole.GUEST, it -> new NotPermitted());
  }

  private DocumentView add(CanvasDocument document, WorkspaceRole role) {
    documents.save(document);
    return announce(document, role);
  }

  private DocumentView announce(CanvasDocument document, WorkspaceRole role) {
    var owner = document.owner();
    announcer.changed(document, List.of(owner));
    cache.evict(owner.value(), document.workspaceId().value());
    return views.of(new DocumentGate.Access(document, owner, role, AccessLevel.EDIT));
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> rename(UUID userId, UUID documentId, String title) {
    return gate.lockForEditing(userId, documentId)
        .<Void>flatMap(access -> {
          var document = access.document();
          var before = document.title();
          return document
              .rename(title, clock.instant())
              .map(ok -> {
                if (!document.title().equals(before)) {
                  documents.save(document);
                  announcer.changed(document, List.of(access.user()));
                  sync.renamed(document.id().value(), document.title().value());
                }
                return null;
              });
        })
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> delete(UUID userId, UUID documentId) {
    return gate.lockForManaging(userId, documentId)
        .<Void>map(access -> {
          var document = access.document();
          document.delete(clock.instant());
          documents.save(document);
          announcer.deleted(document, access.user());
          audit.record(
              document.workspaceId().value(),
              access.user().value(),
              "DOCUMENT_DELETED",
              Map.of("documentId", documentId.toString()));
          sync.deleted(documentId);
          sync.accessChangedForEveryone(documentId);
          return null;
        })
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> transferOwnership(
      UUID userId, UUID documentId, UUID newOwnerId) {
    var newOwner = new UserId(newOwnerId);
    return gate.lockForManaging(userId, documentId)
        .<Void>flatMap(access -> {
          var document = access.document();
          var oldOwner = document.owner();
          if (!oldOwner.equals(access.user())
              && workspaces.roleOf(oldOwner, document.workspaceId()).isPresent()) {
            return Either.left(refusedAdmin(access));
          }
          if (newOwner.equals(oldOwner)) {
            return Either.right(null);
          }
          var role = workspaces.roleOf(newOwner, document.workspaceId());
          if (role.isEmpty()) {
            return Either.left(new SubjectNotFound(newOwnerId));
          }
          if (role.get() == WorkspaceRole.GUEST) {
            return Either.left(new GuestCannotOwn());
          }
          return document
              .transferOwnership(newOwner, policy.maxGrants(), clock.instant())
              .map(ok -> {
                documents.save(document);
                audit.record(
                    document.workspaceId().value(),
                    access.user().value(),
                    "DOCUMENT_OWNER_CHANGED",
                    Map.of(
                        "documentId", documentId.toString(),
                        "from", oldOwner.value().toString(),
                        "to", newOwnerId.toString()));
                cache.evict(newOwnerId, document.workspaceId().value());
                sync.accessChanged(documentId, Set.of(oldOwner.value(), newOwnerId));
                return null;
              });
        })
        .mapLeft(CanvasFailures::of);
  }

  /** Only when its owner has left can an admin give a document to someone else. */
  private static CanvasError refusedAdmin(DocumentGate.Access access) {
    return access.level() == AccessLevel.NONE
        ? new DocumentNotFound(access.document().id())
        : new NotPermitted();
  }
}
