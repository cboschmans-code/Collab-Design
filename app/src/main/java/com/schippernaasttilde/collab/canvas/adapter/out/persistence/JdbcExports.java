package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.ExportQueries;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcExports implements ExportRepository, ExportQueries {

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
  public Optional<CanvasExport> findById(ExportId id) {
    return find(EXPORT, id);
  }

  @Override
  public Optional<CanvasExport> findAndLock(ExportId id) {
    return find(EXPORT + " for update", id);
  }

  private Optional<CanvasExport> find(String sql, ExportId id) {
    return jdbc.sql(sql)
        .param("id", id.value())
        .query((row, number) -> {
          var page = row.getString("page_id");
          return new CanvasExport(
              id,
              new WorkspaceId(Rows.uuid(row, "workspace_id")),
              new DocumentId(Rows.uuid(row, "document_id")),
              row.getLong("snapshot_version"),
              ExportFormat.valueOf(row.getString("format").toUpperCase(Locale.ROOT)),
              page == null ? null : new PageId(page),
              new UserId(Rows.uuid(row, "requested_by")),
              Rows.instant(row, "created_at"),
              ExportStatus.valueOf(row.getString("status")),
              row.getString("object_key"),
              row.getString("error"));
        })
        .optional();
  }

  @Override
  public void save(CanvasExport it) {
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
        .param("id", it.id().value())
        .param("workspace", it.workspaceId().value())
        .param("document", it.documentId().value())
        .param("version", it.snapshotVersion())
        .param("format", it.format().name().toLowerCase(Locale.ROOT))
        .param("page", it.page() == null ? null : it.page().value(), Types.VARCHAR)
        .param("status", it.status().name())
        .param("key", it.objectKey(), Types.VARCHAR)
        .param("error", it.error(), Types.VARCHAR)
        .param("by", it.requestedBy().value())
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
