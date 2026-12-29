package com.schippernaasttilde.collab.canvas.adapter.in.web;

import static com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems.valid;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.CreateDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.CreateDocumentUseCase.CreateDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteDocumentUseCase.DeleteDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.DuplicateDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.DuplicateDocumentUseCase.DuplicateDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryDocuments;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryDocuments.DocumentFilter;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryDocuments.Position;
import com.schippernaasttilde.collab.canvas.application.port.in.RenameDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.RenameDocumentUseCase.RenameDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.TransferOwnershipUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.TransferOwnershipUseCase.TransferOwnership;
import com.schippernaasttilde.collab.canvas.application.view.DocumentSummaryView;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.config.CanvasProperties;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.contracts.canvas.api.DocumentsApi;
import com.schippernaasttilde.contracts.canvas.model.Document;
import com.schippernaasttilde.contracts.canvas.model.DocumentAccess;
import com.schippernaasttilde.contracts.canvas.model.DocumentPage;
import com.schippernaasttilde.contracts.canvas.model.DocumentRename;
import com.schippernaasttilde.contracts.canvas.model.DocumentSummary;
import com.schippernaasttilde.contracts.canvas.model.NewDocument;
import com.schippernaasttilde.contracts.canvas.model.NewOwner;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class DocumentsController implements DocumentsApi {

  private final CreateDocumentUseCase createDocument;
  private final RenameDocumentUseCase renameDocument;
  private final DuplicateDocumentUseCase duplicateDocument;
  private final DeleteDocumentUseCase deleteDocument;
  private final TransferOwnershipUseCase transferOwnership;
  private final QueryDocuments queries;
  private final CanvasProperties properties;

  DocumentsController(
      CreateDocumentUseCase createDocument,
      RenameDocumentUseCase renameDocument,
      DuplicateDocumentUseCase duplicateDocument,
      DeleteDocumentUseCase deleteDocument,
      TransferOwnershipUseCase transferOwnership,
      QueryDocuments queries,
      CanvasProperties properties) {
    this.createDocument = createDocument;
    this.renameDocument = renameDocument;
    this.duplicateDocument = duplicateDocument;
    this.deleteDocument = deleteDocument;
    this.transferOwnership = transferOwnership;
    this.queries = queries;
    this.properties = properties;
  }

  @Override
  public ResponseEntity<DocumentPage> listDocuments(
      UUID workspaceId, String query, Boolean ownedByMe, String cursor, Integer limit) {
    var found =
        queries
            .documents(
                new DocumentFilter(
                    CurrentUser.get().id(),
                    workspaceId,
                    query == null || query.isBlank() ? null : query.strip(),
                    ownedByMe,
                    cursor == null ? null : position(cursor),
                    limit))
            .getOrElseThrow(CanvasProblems::exception);
    var page = new DocumentPage(found.stream().map(DocumentsController::summary).toList());
    if (found.size() == limit) {
      var last = found.getLast();
      page.nextCursor(Cursors.encode(last.lastEditedAt().toString(), last.id().toString()));
    }
    return ResponseEntity.ok(page);
  }

  private static Position position(String cursor) {
    return Cursors.decode(
        cursor, 2, it -> new Position(Instant.parse(it.get(0)), UUID.fromString(it.get(1))));
  }

  private static DocumentSummary summary(DocumentSummaryView it) {
    return new DocumentSummary(
        it.id(), it.title(), it.ownerId(), it.lastEditedAt(), it.hasThumbnail());
  }

  @Override
  public ResponseEntity<Document> createDocument(UUID workspaceId, NewDocument request) {
    return created(
        valid(
                CreateDocument.validateThenCreate(
                    CurrentUser.get().id(), workspaceId, request.getTitle()))
            .flatMap(createDocument::handle));
  }

  @Override
  public ResponseEntity<Document> duplicateDocument(UUID id) {
    return created(duplicateDocument.handle(new DuplicateDocument(CurrentUser.get().id(), id)));
  }

  private ResponseEntity<Document> created(Either<CanvasFailure, DocumentView> result) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(document(result.getOrElseThrow(CanvasProblems::exception)));
  }

  @Override
  public ResponseEntity<Document> getDocument(UUID id) {
    return ResponseEntity.ok(
        document(
            queries
                .document(CurrentUser.get().id(), id)
                .getOrElseThrow(CanvasProblems::exception)));
  }

  private Document document(DocumentView it) {
    return new Document(
            it.id(),
            it.workspaceId(),
            it.title(),
            it.ownerId(),
            it.canEdit() ? DocumentAccess.EDIT : DocumentAccess.VIEW,
            it.canShare(),
            it.canManage(),
            it.collaborationEnabled(),
            it.snapshotVersion(),
            it.sizeBytes(),
            it.lastEditedAt())
        .syncUrl(it.collaborationEnabled() ? properties.syncUrl() : null);
  }

  @Override
  public ResponseEntity<Void> renameDocument(UUID id, DocumentRename request) {
    return done(
        valid(RenameDocument.validateThenCreate(CurrentUser.get().id(), id, request.getTitle()))
            .flatMap(renameDocument::handle));
  }

  @Override
  public ResponseEntity<Void> deleteDocument(UUID id) {
    return done(deleteDocument.handle(new DeleteDocument(CurrentUser.get().id(), id)));
  }

  @Override
  public ResponseEntity<Void> transferOwnership(UUID id, NewOwner request) {
    return done(
        transferOwnership.handle(
            new TransferOwnership(CurrentUser.get().id(), id, request.getUserId())));
  }

  private static ResponseEntity<Void> done(Either<CanvasFailure, Void> result) {
    result.getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.noContent().build();
  }
}
