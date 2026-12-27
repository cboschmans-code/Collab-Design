package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecords;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Not over JPA, which would load the states, of up to 20 MB each. */
@Component
class JdbcSnapshotRecords implements SnapshotRecords {

  private static final String SNAPSHOTS =
      """
      select document_id, version, kind, name, created_by, editor_ids, state_bytes, created_at
      from canvas.snapshots where document_id = :document
      """;

  private final JdbcClient jdbc;

  JdbcSnapshotRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(UUID documentId, long version, NewSnapshot it, Instant now) {
    jdbc.sql(
            """
            insert into canvas.snapshots
              (document_id, version, state, projection, schema_version, state_bytes, kind,
               editor_ids, yjs_version, stream_id, created_at)
            values
              (:document, :version, :state, cast(:projection as jsonb), :schemaVersion, :bytes,
               'AUTO', :editors, :yjsVersion, :streamId, :now)
            """)
        .param("document", documentId)
        .param("version", version)
        .param("state", it.state())
        .param("projection", it.projection(), Types.VARCHAR)
        .param("schemaVersion", it.schemaVersion())
        .param("bytes", it.state().length)
        .param("editors", it.editorIds().toArray(UUID[]::new))
        .param("yjsVersion", it.yjsVersion())
        .param("streamId", it.streamId(), Types.VARCHAR)
        .param("now", Rows.utc(now))
        .update();
  }

  @Override
  public void copy(UUID from, long version, UUID to, Instant now) {
    jdbc.sql(
            """
            insert into canvas.snapshots
              (document_id, version, state, projection, schema_version, state_bytes, kind,
               editor_ids, yjs_version, created_at)
            select :to, 1, state, jsonb_set(projection, '{documentId}', to_jsonb(:toText::text)),
              schema_version, state_bytes, 'AUTO', '{}', yjs_version, :now
            from canvas.snapshots where document_id = :from and version = :version
            """)
        .param("to", to)
        .param("toText", to.toString())
        .param("now", Rows.utc(now))
        .param("from", from)
        .param("version", version)
        .update();
  }

  @Override
  public Optional<SnapshotRecord> find(UUID documentId, long version) {
    return jdbc.sql(SNAPSHOTS + " and version = :version")
        .param("document", documentId)
        .param("version", version)
        .query(JdbcSnapshotRecords::snapshot)
        .optional();
  }

  @Override
  public Optional<SnapshotRecord> findByStreamId(UUID documentId, String streamId) {
    return jdbc.sql(SNAPSHOTS + " and stream_id = :streamId")
        .param("document", documentId)
        .param("streamId", streamId)
        .query(JdbcSnapshotRecords::snapshot)
        .optional();
  }

  private static SnapshotRecord snapshot(ResultSet row, int number) throws SQLException {
    return new SnapshotRecord(
        Rows.uuid(row, "document_id"),
        row.getLong("version"),
        row.getString("kind"),
        row.getString("name"),
        Rows.uuid(row, "created_by"),
        Rows.uuids(row, "editor_ids"),
        row.getLong("state_bytes"),
        Rows.instant(row, "created_at"));
  }

  @Override
  public Optional<String> projection(UUID documentId, long version) {
    return jdbc.sql(
            """
            select projection::text from canvas.snapshots
            where document_id = :document and version = :version and projection is not null
            """)
        .param("document", documentId)
        .param("version", version)
        .query(String.class)
        .optional();
  }

  @Override
  public void name(UUID documentId, long version, String name, UUID by) {
    jdbc.sql(
            """
            update canvas.snapshots set kind = 'NAMED', name = :name, created_by = :by
            where document_id = :document and version = :version
            """)
        .param("name", name)
        .param("by", by)
        .param("document", documentId)
        .param("version", version)
        .update();
  }
}
