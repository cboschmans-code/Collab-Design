package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.TransferOwnershipUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.GuestCannotOwn;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.SubjectNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Map;
import java.util.Set;

public class TransferOwnershipHandler implements TransferOwnershipUseCase {

  private final DocumentRepository documents;
  private final DocumentGate gate;
  private final Workspaces workspaces;
  private final SyncNotifier sync;
  private final AccessCache cache;
  private final AuditTrail audit;
  private final CanvasPolicy policy;
  private final Clock clock;

  public TransferOwnershipHandler(
      DocumentRepository documents,
      DocumentGate gate,
      Workspaces workspaces,
      SyncNotifier sync,
      AccessCache cache,
      AuditTrail audit,
      CanvasPolicy policy,
      Clock clock) {
    this.documents = documents;
    this.gate = gate;
    this.workspaces = workspaces;
    this.sync = sync;
    this.cache = cache;
    this.audit = audit;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(TransferOwnership command) {
    var documentId = command.documentId();
    var newOwnerId = command.newOwnerId();
    var newOwner = new UserId(newOwnerId);
    return gate.lockForManaging(command.userId(), documentId)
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
