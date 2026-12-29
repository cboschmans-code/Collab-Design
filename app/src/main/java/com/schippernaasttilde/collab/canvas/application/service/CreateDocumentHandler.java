package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.CreateDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasDocumentFactory;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class CreateDocumentHandler implements CreateDocumentUseCase {

  private final DocumentRepository documents;
  private final NewDocuments newDocuments;
  private final CanvasDocumentFactory factory;

  public CreateDocumentHandler(
      DocumentRepository documents, NewDocuments newDocuments, CanvasDocumentFactory factory) {
    this.documents = documents;
    this.newDocuments = newDocuments;
    this.factory = factory;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, DocumentView> handle(CreateDocument command) {
    var owner = new UserId(command.userId());
    var workspace = new WorkspaceId(command.workspaceId());
    return newDocuments
        .requireCreator(owner, workspace)
        .flatMap(role ->
            factory
                .create(workspace, command.title(), owner)
                .toEither()
                .<CanvasError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
                .map(document -> {
                  documents.save(document);
                  return newDocuments.announce(document, role);
                }))
        .mapLeft(CanvasFailures::of);
  }
}
