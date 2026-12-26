package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRetention;
import com.schippernaasttilde.collab.canvas.domain.model.AutomaticSnapshot;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcDocumentRetention implements DocumentRetention {

  private static final String EXPIRED =
      """
      select d.id, d.workspace_id, d.thumbnail_key
      from canvas.documents d
      """;

  private final JdbcClient jdbc;

  JdbcDocumentRetention(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Expired> deletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    return jdbc.sql(
            EXPIRED
                + """
                where d.deleted_at < :cutoff and d.workspace_id <> all(:skipped)
                order by d.id limit :limit for update of d
                """)
        .param("cutoff", Rows.utc(cutoff))
        .param("skipped", skipWorkspaces.toArray(UUID[]::new))
        .param("limit", limit)
        .query(JdbcDocumentRetention::expired)
        .list();
  }

  @Override
  public List<Expired> ofWorkspace(UUID workspaceId, int limit) {
    return jdbc.sql(
            EXPIRED
                + "where d.workspace_id = :workspace order by d.id limit :limit for update of d")
        .param("workspace", workspaceId)
        .param("limit", limit)
        .query(JdbcDocumentRetention::expired)
        .list();
  }

  private static Expired expired(ResultSet row, int number) throws SQLException {
    return new Expired(
        Rows.uuid(row, "id"),
        Rows.uuid(row, "workspace_id"),
        row.getString("thumbnail_key") == null
            ? List.of()
            : List.of(row.getString("thumbnail_key")));
  }

  @Override
  public void purge(List<UUID> documentIds) {
    for (var sql :
        List.of(
            """
            delete from canvas.comments where thread_id in
              (select id from canvas.comment_threads where document_id = any(:ids))
            """,
            "delete from canvas.comment_threads where document_id = any(:ids)",
            "delete from canvas.snapshots where document_id = any(:ids)",
            "delete from canvas.document_grants where document_id = any(:ids)",
            "delete from canvas.documents where id = any(:ids)")) {
      jdbc.sql(sql).param("ids", documentIds.toArray(UUID[]::new)).update();
    }
  }

  @Override
  public int purgeComments(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    var threads =
        jdbc.sql(
                """
                delete from canvas.comments where id in (
                  select c.id from canvas.comments c
                  join canvas.comment_threads t on t.id = c.thread_id
                  where c.deleted_at < :cutoff and t.workspace_id <> all(:skipped)
                  order by c.id limit :limit)
                returning thread_id
                """)
            .param("cutoff", Rows.utc(cutoff))
            .param("skipped", skipWorkspaces.toArray(UUID[]::new))
            .param("limit", limit)
            .query(UUID.class)
            .list();
    jdbc.sql(
            """
            delete from canvas.comment_threads t where t.id = any(:ids)
              and not exists (select 1 from canvas.comments c where c.thread_id = t.id)
            """)
        .param("ids", threads.toArray(UUID[]::new))
        .update();
    return threads.size();
  }

  @Override
  public void purgeSettings(UUID workspaceId) {
    jdbc.sql("delete from canvas.workspace_settings where workspace_id = ?")
        .param(workspaceId)
        .update();
  }

  @Override
  public List<Thinnable> withOldSnapshots(Instant cutoff, UUID after, int limit) {
    return jdbc.sql(
            """
            select d.id, d.workspace_id, d.current_snapshot_version from canvas.documents d
            where d.id > :after and exists (
              select 1 from canvas.snapshots s
              where s.document_id = d.id and s.kind = 'AUTO' and s.created_at < :cutoff
                and s.version <> d.current_snapshot_version)
            order by d.id limit :limit
            """)
        .param("after", after)
        .param("cutoff", Rows.utc(cutoff))
        .param("limit", limit)
        .query((row, number) ->
            new Thinnable(
                Rows.uuid(row, "id"),
                Rows.uuid(row, "workspace_id"),
                row.getLong("current_snapshot_version")))
        .list();
  }

  @Override
  public List<AutomaticSnapshot> automaticSnapshots(UUID documentId) {
    return jdbc.sql(
            """
            select version, created_at from canvas.snapshots
            where document_id = ? and kind = 'AUTO'
            """)
        .param(documentId)
        .query((row, number) ->
            new AutomaticSnapshot(row.getLong("version"), Rows.instant(row, "created_at")))
        .list();
  }

  @Override
  public int deleteSnapshots(UUID documentId, List<Long> versions) {
    return jdbc.sql(
            """
            delete from canvas.snapshots s using canvas.documents d
            where d.id = s.document_id and s.document_id = :document and s.kind = 'AUTO'
              and s.version <> d.current_snapshot_version and s.version = any(:versions)
            """)
        .param("document", documentId)
        .param("versions", versions.toArray(Long[]::new))
        .update();
  }
}
