package com.schippernaasttilde.collab.canvas;

import java.util.UUID;

public record SnapshotData(
    UUID documentId,
    long snapshotVersion,
    byte[] yjsState,
    String projectionJson,
    int schemaVersion) {}
