package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.SnapshotData;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.application.view.DocumentSummaryView;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcDocumentQueries implements DocumentQueries {

  /** The same rules as AccessResolver, for many documents at once. */
  private static final String READABLE =
      """
      from canvas.documents d
      where d.workspace_id = :workspace and d.deleted_at is null
        and (:seesAll or d.owner_id = :user or exists (
          select 1 from canvas.document_grants g
          where g.document_id = d.id and (
            (g.subject_type = 'USER' and g.subject_id = :user)
            or (not :guest and (g.subject_type = 'WORKSPACE'
              or (g.subject_type = 'CHANNEL' and g.subject_id = any(:channels)))))))
      """;

  private final JdbcClient jdbc;

  JdbcDocumentQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> readableIds(Reader reader) {
    return new LinkedHashSet<>(
        readable("select d.id " + READABLE, reader).query(UUID.class).list());
  }

  @Override
  public List<DocumentSummaryView> readable(Reader reader, Filter filter) {
    var sql =
        new StringBuilder("select d.id, d.title, d.owner_id, d.last_edited_at, d.thumbnail_key ")
            .append(READABLE);
    if (filter.owned()) {
      sql.append(" and d.owner_id = :user");
    }
    if (filter.title() != null) {
      sql.append(" and strpos(lower(d.title), lower(:title)) > 0");
    }
    if (filter.beforeId() != null) {
      sql.append(" and (d.last_edited_at, d.id) < (:beforeEditedAt, :beforeId)");
    }
    sql.append(" order by d.last_edited_at desc, d.id desc limit :limit");
    var statement = readable(sql.toString(), reader).param("limit", filter.limit());
    if (filter.title() != null) {
      statement = statement.param("title", filter.title());
    }
    if (filter.beforeId() != null) {
      statement =
          statement
              .param("beforeEditedAt", Rows.utc(filter.beforeEditedAt()))
              .param("beforeId", filter.beforeId());
    }
    return statement
        .query((row, number) ->
            new DocumentSummaryView(
                Rows.uuid(row, "id"),
                row.getString("title"),
                Rows.uuid(row, "owner_id"),
                Rows.instant(row, "last_edited_at"),
                row.getString("thumbnail_key") != null))
        .list();
  }

  private JdbcClient.StatementSpec readable(String sql, Reader reader) {
    return jdbc.sql(sql)
        .param("workspace", reader.workspaceId())
        .param("user", reader.userId())
        .param("seesAll", reader.role() == WorkspaceMembership.Role.OWNER)
        .param("guest", reader.role() == WorkspaceMembership.Role.GUEST)
        .param("channels", reader.joinedChannels().toArray(UUID[]::new));
  }

  @Override
  public List<VersionView> versions(UUID documentId, Long before, int limit) {
    return jdbc.sql(
            """
            select version, name, created_by, editor_ids, state_bytes, created_at
            from canvas.snapshots where document_id = :document and version < :before
            order by version desc limit :limit
            """)
        .param("document", documentId)
        .param("before", before == null ? Long.MAX_VALUE : before)
        .param("limit", limit)
        .query((row, number) ->
            new VersionView(
                row.getLong("version"),
                row.getString("name"),
                Rows.uuid(row, "created_by"),
                Rows.uuids(row, "editor_ids"),
                row.getLong("state_bytes"),
                Rows.instant(row, "created_at")))
        .list();
  }

  @Override
  public List<UUID> sharedWith(UUID userId, UUID workspaceId) {
    return jdbc.sql(
            """
            select d.id from canvas.document_grants g
            join canvas.documents d on d.id = g.document_id
            where g.subject_type = 'USER' and g.subject_id = :user and d.workspace_id = :workspace
            order by d.id
            """)
        .param("user", userId)
        .param("workspace", workspaceId)
        .query(UUID.class)
        .list();
  }

  @Override
  public Optional<StateView> state(UUID documentId, long version) {
    return jdbc.sql(
            """
            select d.workspace_id, s.state_bytes from canvas.snapshots s
            join canvas.documents d on d.id = s.document_id
            where s.document_id = :document and s.version = :version
            """)
        .param("document", documentId)
        .param("version", version)
        .query((row, number) -> {
          var size = row.getLong("state_bytes");
          return new StateView(
              Rows.uuid(row, "workspace_id"),
              version,
              size,
              new StoredState(jdbc, documentId, version, size));
        })
        .optional();
  }

  @Override
  public Optional<SnapshotData> snapshot(UUID documentId, long version) {
    return jdbc.sql(
            """
            select state, projection::text as projection, schema_version from canvas.snapshots
            where document_id = :document and version = :version
            """)
        .param("document", documentId)
        .param("version", version)
        .query((row, number) ->
            new SnapshotData(
                documentId,
                version,
                row.getBytes("state"),
                row.getString("projection"),
                row.getInt("schema_version")))
        .optional();
  }
}
