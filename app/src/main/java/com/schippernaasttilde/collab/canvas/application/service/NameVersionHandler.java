package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.NameVersionUseCase;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class NameVersionHandler implements NameVersionUseCase {

  private final SnapshotRepository snapshots;
  private final DocumentGate gate;

  public NameVersionHandler(SnapshotRepository snapshots, DocumentGate gate) {
    this.snapshots = snapshots;
    this.gate = gate;
  }

  /** The lock keeps the latest version the latest until it has its name. */
  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, VersionView> handle(NameVersion command) {
    return gate.lockForEditing(command.userId(), command.documentId())
        .flatMap(access ->
            VersionName.validateThenCreate(command.name())
                .toEither()
                .<CanvasError>mapLeft(error -> error)
                .flatMap(valid -> {
                  var document = access.document();
                  var version = document.snapshotVersion();
                  if (version == 0) {
                    return Either.left(new VersionNotFound(0));
                  }
                  snapshots.name(document.id(), version, valid, access.user());
                  return Either.right(view(snapshots.find(document.id(), version).orElseThrow()));
                }))
        .mapLeft(CanvasFailures::of);
  }

  private static VersionView view(Snapshot it) {
    return new VersionView(
        it.version(),
        it.name() == null ? null : it.name().value(),
        it.namedBy() == null ? null : it.namedBy().value(),
        it.editors().stream().map(UserId::value).toList(),
        it.stateBytes(),
        it.createdAt());
  }
}
