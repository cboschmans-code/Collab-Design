package com.schippernaasttilde.collab.canvas.adapter.in.api;

import com.schippernaasttilde.collab.canvas.CanvasSnapshots;
import com.schippernaasttilde.collab.canvas.SnapshotData;
import com.schippernaasttilde.collab.canvas.application.port.in.ReadSnapshots;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class CanvasSnapshotsAdapter implements CanvasSnapshots {

  private final ReadSnapshots snapshots;

  CanvasSnapshotsAdapter(ReadSnapshots snapshots) {
    this.snapshots = snapshots;
  }

  @Override
  public Optional<SnapshotData> latest(UUID documentId) {
    return snapshots.latest(documentId);
  }

  @Override
  public Optional<SnapshotData> version(UUID documentId, long snapshotVersion) {
    return snapshots.version(documentId, snapshotVersion);
  }
}
