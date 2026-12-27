package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecords.NewSnapshot;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotKind;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class SnapshotRecordMapper {

  private SnapshotRecordMapper() {}

  /** The state stays the same array: it can be 20 MB. */
  static NewSnapshot toRecord(SnapshotContent content) {
    return new NewSnapshot(
        content.state(),
        content.projection(),
        content.schemaVersion(),
        content.editors().stream().map(UserId::value).toList(),
        content.yjsVersion(),
        content.streamId());
  }

  static Snapshot toDomain(SnapshotRecord stored) {
    return new Snapshot(
        new DocumentId(stored.documentId()),
        stored.version(),
        SnapshotKind.valueOf(stored.kind()),
        stored.name() == null ? null : new VersionName(stored.name()),
        stored.namedBy() == null ? null : new UserId(stored.namedBy()),
        stored.editorIds().stream().map(UserId::new).toList(),
        stored.stateBytes(),
        stored.createdAt());
  }
}
