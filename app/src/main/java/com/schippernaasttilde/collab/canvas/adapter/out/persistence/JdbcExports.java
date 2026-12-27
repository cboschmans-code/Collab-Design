package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.ExportQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecords;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcExports implements ExportRecords, ExportQueries {

  private static final String EXPORT =
      """
      select id, workspace_id, document_id, snapshot_version, format, page_id, requested_by,
        created_at, status, object_key, error
      from canvas.exports where id = :id
      """;

  private final JdbcClient jdbc;

  JdbcExports(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<ExportRecord> findById(UUID id) {
    return find(EXPORT, id);
  }

  @Override
  public Optional<ExportRecord> findAndLock(UUID id) {
    return find(EXPORT + " for update", id);
  }

  private Optional<ExportRecord> find(String sql, UUID id) {
    return jdbc.sql(sql)
        .param("id", id)
        .query((row, number) ->
            new ExportRecord(
                id,
                Rows.uuid(row, "workspace_id"),
                Rows.uuid(row, "document_id"),
                row.getLong("snapshot_version"),
                ExportView.Format.valueOf(row.getString("format").toUpperCase(Locale.ROOT)),
                row.getString("page_id"),
                Rows.uuid(row, "requested_by"),
                Rows.instant(row, "created_at"),
                ExportView.Status.valueOf(row.getString("status")),
                row.getString("object_key"),
                row.getString("error")))
        .optional();
  }

  @Override
  public void save(ExportRecord it) {
    jdbc.sql(
            """
            insert into canvas.exports
              (id, workspace_id, document_id, snapshot_version, format, page_id, status,
               object_key, error, requested_by, created_at, updated_at)
            values
              (:id, :workspace, :document, :version, :format, :page, :status, :key, :error, :by,
               :created, now())
            on conflict (id) do update set status = excluded.status,
              object_key = excluded.object_key, error = excluded.error, updated_at = now()
            """)
        .param("id", it.id())
        .param("workspace", it.workspaceId())
        .param("document", it.documentId())
        .param("version", it.snapshotVersion())
        .param("format", it.format().name().toLowerCase(Locale.ROOT))
        .param("page", it.pageId(), Types.VARCHAR)
        .param("status", it.status().name())
        .param("key", it.objectKey(), Types.VARCHAR)
        .param("error", it.error(), Types.VARCHAR)
        .param("by", it.requestedBy())
        .param("created", Rows.utc(it.createdAt()))
        .update();
  }

  @Override
  public List<UUID> requestedBefore(Instant cutoff, int limit) {
    return jdbc.sql(
            """
            select id from canvas.exports
            where status = 'REQUESTED' and created_at < :cutoff order by created_at limit :limit
            """)
        .param("cutoff", Rows.utc(cutoff))
        .param("limit", limit)
        .query(UUID.class)
        .list();
  }

  @Override
  public List<Expired> createdBefore(Instant cutoff, int limit) {
    return jdbc.sql(
            """
            select id, object_key from canvas.exports
            where created_at < :cutoff order by created_at limit :limit
            """)
        .param("cutoff", Rows.utc(cutoff))
        .param("limit", limit)
        .query((row, number) -> new Expired(Rows.uuid(row, "id"), row.getString("object_key")))
        .list();
  }

  @Override
  public void delete(List<UUID> ids) {
    jdbc.sql("delete from canvas.exports where id = any(:ids)")
        .param("ids", ids.toArray(UUID[]::new))
        .update();
  }
}
