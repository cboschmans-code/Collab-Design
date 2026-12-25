package com.schippernaasttilde.collab.canvas;

import java.util.Optional;
import java.util.UUID;

/** Stored snapshots, for the worker. */
public interface CanvasSnapshots {

  Optional<SnapshotData> latest(UUID documentId);

  Optional<SnapshotData> version(UUID documentId, long snapshotVersion);
}
