package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/** A stored state, without its bytes. Only its name can change. */
@ValueObject
public record Snapshot(
    DocumentId documentId,
    long version,
    SnapshotKind kind,
    VersionName name,
    UserId namedBy,
    List<UserId> editors,
    long stateBytes,
    Instant createdAt) {}
