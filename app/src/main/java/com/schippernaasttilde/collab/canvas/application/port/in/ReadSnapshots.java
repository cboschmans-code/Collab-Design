package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.SnapshotData;
import java.util.Optional;
import java.util.UUID;

/** For the worker, without an access check. */
public interface ReadSnapshots {

  Optional<SnapshotData> latest(UUID documentId);

  Optional<SnapshotData> version(UUID documentId, long version);
}
