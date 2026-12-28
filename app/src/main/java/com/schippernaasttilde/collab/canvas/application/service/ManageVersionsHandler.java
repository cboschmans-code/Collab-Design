package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageVersions;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class ManageVersionsHandler implements ManageVersions {

  private final DocumentGate gate;
  private final SnapshotRepository snapshots;
  private final DocumentQueries queries;

  public ManageVersionsHandler(
      DocumentGate gate, SnapshotRepository snapshots, DocumentQueries queries) {
    this.gate = gate;
    this.snapshots = snapshots;
    this.queries = queries;
  }

  @Override
  public Either<CanvasFailure, List<VersionView>> list(
      UUID userId, UUID documentId, Long before, int limit) {
    return gate.viewable(userId, documentId)
        .map(it -> queries.versions(documentId, before, limit))
        .mapLeft(CanvasFailures::of);
  }

  /** The lock keeps the latest version the latest until it has its name. */
  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, VersionView> name(UUID userId, UUID documentId, String name) {
    return gate.lockForEditing(userId, documentId)
        .flatMap(access ->
            VersionName.validateThenCreate(name)
                .toEither()
                .<CanvasError>mapLeft(error -> new InvalidRequest(List.of(error)))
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

  @Override
  public Either<CanvasFailure, StateView> state(UUID userId, UUID documentId, long version) {
    return gate.viewable(userId, documentId)
        .flatMap(it ->
            queries
                .state(documentId, version)
                .<Either<CanvasError, StateView>>map(Either::right)
                .orElseGet(() -> Either.left(new VersionNotFound(version))))
        .mapLeft(CanvasFailures::of);
  }
}
