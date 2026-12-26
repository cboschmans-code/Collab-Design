package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotKind;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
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
class JdbcSnapshotRepository implements SnapshotRepository {

  private static final String SNAPSHOTS =
      """
      select document_id, version, kind, name, created_by, editor_ids, state_bytes, created_at
      from canvas.snapshots where document_id = :document
      """;

  private final JdbcClient jdbc;

  JdbcSnapshotRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(DocumentId documentId, long version, SnapshotContent it, Instant now) {
    jdbc.sql(
            """
            insert into canvas.snapshots
              (document_id, version, state, projection, schema_version, state_bytes, kind,
               editor_ids, yjs_version, stream_id, created_at)
            values
              (:document, :version, :state, cast(:projection as jsonb), :schemaVersion, :bytes,
               'AUTO', :editors, :yjsVersion, :streamId, :now)
            """)
        .param("document", documentId.value())
        .param("version", version)
        .param("state", it.state())
        .param("projection", it.projection(), Types.VARCHAR)
        .param("schemaVersion", it.schemaVersion())
        .param("bytes", it.state().length)
        .param("editors", it.editors().stream().map(UserId::value).toArray(UUID[]::new))
        .param("yjsVersion", it.yjsVersion())
        .param("streamId", it.streamId(), Types.VARCHAR)
        .param("now", Rows.utc(now))
        .update();
  }

  @Override
  public void copy(DocumentId from, long version, DocumentId to, Instant now) {
    jdbc.sql(
            """
            insert into canvas.snapshots
              (document_id, version, state, projection, schema_version, state_bytes, kind,
               editor_ids, yjs_version, created_at)
            select :to, 1, state, jsonb_set(projection, '{documentId}', to_jsonb(:toText::text)),
              schema_version, state_bytes, 'AUTO', '{}', yjs_version, :now
            from canvas.snapshots where document_id = :from and version = :version
            """)
        .param("to", to.value())
        .param("toText", to.value().toString())
        .param("now", Rows.utc(now))
        .param("from", from.value())
        .param("version", version)
        .update();
  }

  @Override
  public Optional<Snapshot> find(DocumentId documentId, long version) {
    return jdbc.sql(SNAPSHOTS + " and version = :version")
        .param("document", documentId.value())
        .param("version", version)
        .query(JdbcSnapshotRepository::snapshot)
        .optional();
  }

  @Override
  public Optional<Snapshot> findByStreamId(DocumentId documentId, String streamId) {
    return jdbc.sql(SNAPSHOTS + " and stream_id = :streamId")
        .param("document", documentId.value())
        .param("streamId", streamId)
        .query(JdbcSnapshotRepository::snapshot)
        .optional();
  }

  private static Snapshot snapshot(ResultSet row, int number) throws SQLException {
    var name = row.getString("name");
    var namedBy = Rows.uuid(row, "created_by");
    return new Snapshot(
        new DocumentId(Rows.uuid(row, "document_id")),
        row.getLong("version"),
        SnapshotKind.valueOf(row.getString("kind")),
        name == null ? null : new VersionName(name),
        namedBy == null ? null : new UserId(namedBy),
        Rows.uuids(row, "editor_ids").stream().map(UserId::new).toList(),
        row.getLong("state_bytes"),
        Rows.instant(row, "created_at"));
  }

  @Override
  public Optional<String> projection(DocumentId documentId, long version) {
    return jdbc.sql(
            """
            select projection::text from canvas.snapshots
            where document_id = :document and version = :version and projection is not null
            """)
        .param("document", documentId.value())
        .param("version", version)
        .query(String.class)
        .optional();
  }

  @Override
  public void name(DocumentId documentId, long version, VersionName name, UserId by) {
    jdbc.sql(
            """
            update canvas.snapshots set kind = 'NAMED', name = :name, created_by = :by
            where document_id = :document and version = :version
            """)
        .param("name", name.value())
        .param("by", by.value())
        .param("document", documentId.value())
        .param("version", version)
        .update();
  }
}
