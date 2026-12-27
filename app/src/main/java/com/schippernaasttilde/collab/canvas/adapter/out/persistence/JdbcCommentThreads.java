package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.CommentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecords;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcCommentThreads implements CommentThreadRecords, CommentQueries {

  private static final String THREADS =
      """
      select t.id, t.workspace_id, t.document_id, t.page_id, t.created_by, t.created_at,
        t.resolved_at, t.resolved_by, t.anchor->>'nodeId' as node_id,
        (t.anchor->>'x')::float8 as x, (t.anchor->>'y')::float8 as y
      from canvas.comment_threads t
      """;

  private final JdbcClient jdbc;

  JdbcCommentThreads(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<CommentThreadRecord> findAndLock(UUID id) {
    return jdbc.sql(THREADS + " where t.id = :id for update")
        .param("id", id)
        .query((row, number) ->
            new CommentThreadRecord(
                id,
                Rows.uuid(row, "workspace_id"),
                Rows.uuid(row, "document_id"),
                row.getString("page_id"),
                row.getString("node_id"),
                row.getDouble("x"),
                row.getDouble("y"),
                Rows.uuid(row, "created_by"),
                Rows.instant(row, "created_at"),
                Rows.instant(row, "resolved_at"),
                Rows.uuid(row, "resolved_by"),
                comments(id)))
        .optional();
  }

  private List<CommentRecord> comments(UUID thread) {
    return jdbc.sql(
            """
            select id, author_id, body, created_at, edited_at, deleted_at
            from canvas.comments where thread_id = ? order by id
            """)
        .param(thread)
        .query((row, number) ->
            new CommentRecord(
                Rows.uuid(row, "id"),
                Rows.uuid(row, "author_id"),
                row.getString("body"),
                Rows.instant(row, "created_at"),
                Rows.instant(row, "edited_at"),
                Rows.instant(row, "deleted_at")))
        .list();
  }

  @Override
  public void save(CommentThreadRecord it) {
    jdbc.sql(
            """
            insert into canvas.comment_threads
              (id, workspace_id, document_id, page_id, anchor, created_by, created_at,
               resolved_at, resolved_by, updated_at)
            values
              (:id, :workspace, :document, :page, jsonb_strip_nulls(jsonb_build_object(
                'nodeId', :node::text, 'x', :x::float8, 'y', :y::float8)), :by, :created,
               :resolvedAt, :resolvedBy, now())
            on conflict (id) do update set resolved_at = excluded.resolved_at,
              resolved_by = excluded.resolved_by, updated_at = now(),
              version = canvas.comment_threads.version + 1
            """)
        .param("id", it.id())
        .param("workspace", it.workspaceId())
        .param("document", it.documentId())
        .param("page", it.pageId())
        .param("node", it.nodeId(), Types.VARCHAR)
        .param("x", it.x())
        .param("y", it.y())
        .param("by", it.startedBy())
        .param("created", Rows.utc(it.createdAt()))
        .param("resolvedAt", utc(it.resolvedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .param("resolvedBy", it.resolvedBy(), Types.OTHER)
        .update();
    var stored = Set.copyOf(comments(it.id()));
    it.comments().stream()
        .filter(comment -> !stored.contains(comment))
        .forEach(comment -> save(it.id(), comment));
  }

  private void save(UUID thread, CommentRecord it) {
    jdbc.sql(
            """
            insert into canvas.comments
              (id, thread_id, author_id, body, created_at, edited_at, deleted_at)
            values (:id, :thread, :author, :body, :created, :edited, :deleted)
            on conflict (id) do update set body = excluded.body, edited_at = excluded.edited_at,
              deleted_at = excluded.deleted_at
            """)
        .param("id", it.id())
        .param("thread", thread)
        .param("author", it.authorId())
        .param("body", it.body())
        .param("created", Rows.utc(it.createdAt()))
        .param("edited", utc(it.editedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .param("deleted", utc(it.deletedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .update();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : Rows.utc(instant);
  }

  @Override
  public List<CommentThreadView> threads(UUID documentId, Boolean resolved, UUID after, int limit) {
    var sql =
        new StringBuilder(THREADS)
            .append(
                """
                where t.document_id = :document and t.id > :after and exists (
                  select 1 from canvas.comments c
                  where c.thread_id = t.id and c.deleted_at is null)
                """);
    if (resolved != null) {
      sql.append(resolved ? " and t.resolved_at is not null" : " and t.resolved_at is null");
    }
    var comments = new LinkedHashMap<UUID, List<CommentThreadView.CommentView>>();
    var threads =
        jdbc.sql(sql.append(" order by t.id limit :limit").toString())
            .param("document", documentId)
            .param("after", after == null ? new UUID(0, 0) : after)
            .param("limit", limit)
            .query((row, number) -> {
              var id = Rows.uuid(row, "id");
              var ofThread = new ArrayList<CommentThreadView.CommentView>();
              comments.put(id, ofThread);
              return new CommentThreadView(
                  id,
                  row.getString("page_id"),
                  row.getString("node_id"),
                  row.getDouble("x"),
                  row.getDouble("y"),
                  Rows.uuid(row, "created_by"),
                  Rows.instant(row, "created_at"),
                  Rows.instant(row, "resolved_at"),
                  Rows.uuid(row, "resolved_by"),
                  ofThread);
            })
            .list();
    jdbc.sql(
            """
            select id, thread_id, author_id, body, created_at, edited_at from canvas.comments
            where thread_id = any(:threads) and deleted_at is null order by id
            """)
        .param("threads", comments.keySet().toArray(UUID[]::new))
        .query(row -> {
          comments
              .get(Rows.uuid(row, "thread_id"))
              .add(
                  new CommentThreadView.CommentView(
                      Rows.uuid(row, "id"),
                      Rows.uuid(row, "author_id"),
                      row.getString("body"),
                      Rows.instant(row, "created_at"),
                      Rows.instant(row, "edited_at")));
        });
    // The last comment of a thread can have gone between the two queries.
    return threads.stream().filter(it -> !it.comments().isEmpty()).toList();
  }
}
