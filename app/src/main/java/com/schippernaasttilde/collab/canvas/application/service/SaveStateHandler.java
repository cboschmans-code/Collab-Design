package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.SaveStateUseCase;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.CollaborationOn;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.List;

public class SaveStateHandler implements SaveStateUseCase {

  private final DocumentGate gate;
  private final DocumentViews views;
  private final SnapshotWriter writer;

  public SaveStateHandler(DocumentGate gate, DocumentViews views, SnapshotWriter writer) {
    this.gate = gate;
    this.views = views;
    this.writer = writer;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, StoredSnapshot> handle(SaveState command) {
    return gate.lockForEditing(command.userId(), command.documentId())
        .flatMap(access -> {
          var document = access.document();
          return views.isCollaborationOn(document.workspaceId())
              ? Either.left(new CollaborationOn(document.workspaceId()))
              : writer.add(
                  document,
                  command.baseVersion(),
                  command.state(),
                  command.projection(),
                  List.of(access.user()),
                  command.yjsVersion(),
                  null);
        })
        .mapLeft(CanvasFailures::of);
  }
}
