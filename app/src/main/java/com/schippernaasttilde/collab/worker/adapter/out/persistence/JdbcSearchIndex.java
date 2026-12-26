package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import com.schippernaasttilde.collab.worker.application.view.SearchHitView;
import com.schippernaasttilde.collab.worker.application.view.SearchPosition;
import com.schippernaasttilde.collab.worker.domain.model.search.SearchEntry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** PostgreSQL full-text search. In both roles: the worker fills it, the app asks it. */
@Component
class JdbcSearchIndex implements SearchIndex {

  /** Two characters that nobody types mark what matched; the marks for clients come later. */
  private static final String HEADLINE =
      "StartSel=\uE000, StopSel=\uE001, MinWords=15, MaxWords=35";

  private static final String SEARCH =
      """
      with by_text as (
        select * from worker.search_entries
        where /*filters*/
          and tsv @@ websearch_to_tsquery('simple', worker.f_unaccent(:text))
        order by created_at desc limit 5000
      ), by_title as (
        select * from worker.search_entries
        where /*filters*/
          and (/*title*/)
          and not tsv @@ websearch_to_tsquery('simple', worker.f_unaccent(:text))
        order by created_at desc limit 5000
      ), found as (
        select id, kind, container_id, title, body, author_id, created_at,
          1 + ts_rank_cd(tsv, websearch_to_tsquery('simple', worker.f_unaccent(:text))) as score
        from by_text
        union all
        select id, kind, container_id, title, body, author_id, created_at,
          word_similarity(worker.f_unaccent(:text), worker.f_unaccent(title))
        from by_title
      ), ranked as (
        select *, round(cast(score as numeric), 6) as rank from found
      ), page as (
        select * from ranked /*next*/
        order by rank desc, created_at desc, id desc limit :limit
      )
      select page.*, ts_headline('worker.simple_unaccent', body,
        websearch_to_tsquery('worker.simple_unaccent', :text), :headline) as snippet
      from page order by rank desc, created_at desc, id desc
      """;

  /** Contains the text, or, for files, looks like it. */
  private static final String TITLE =
      """
      worker.f_unaccent(title) ilike worker.f_unaccent(:like)
        or kind = 'FILE' and worker.f_unaccent(:text) <% worker.f_unaccent(title)
      """;

  /**
   * Has a word that starts with it. The index has groups of three characters, so not "contains".
   */
  private static final String TITLE_FOR_SHORT_TEXT =
      "worker.f_unaccent(:text) <% worker.f_unaccent(title)";

  private static final int SHORT = 3;

  private final JdbcClient jdbc;

  JdbcSearchIndex(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void upsert(SearchEntry it, Instant at) {
    // Waits for a removal that is going on, or the removal waits for us and finds the new entry.
    jdbc.sql(
            """
            select pg_advisory_xact_lock_shared(hashtextextended(cast(it as text), 0))
            from unnest(array[:id, :container, :workspace]) it
            """)
        .param("id", it.id())
        .param("container", it.containerId())
        .param("workspace", it.workspaceId())
        .query((row, number) -> 0)
        .list();
    jdbc.sql(
            """
            insert into worker.search_entries (id, workspace_id, kind, container_id, container_kind,
              author_id, title, body, source_version, created_at, updated_at)
            select :id, :workspace, :kind, :container, :containerKind, :author, :title, :body,
              :version, :createdAt, now()
            where not exists (
              select 1 from worker.search_removals
              where id in (:id, :container, :workspace) and removed_at >= :at)
            on conflict (id) do update
              set title = excluded.title, body = excluded.body,
                  source_version = excluded.source_version, updated_at = excluded.updated_at
              where search_entries.source_version < excluded.source_version
            """)
        .param("id", it.id())
        .param("workspace", it.workspaceId())
        .param("kind", it.kind().name())
        .param("container", it.containerId())
        .param("containerKind", it.containerKind().name())
        .param("author", it.authorId(), Types.OTHER)
        .param("title", it.title(), Types.VARCHAR)
        .param("body", it.body(), Types.VARCHAR)
        .param("version", it.sourceVersion())
        .param("createdAt", utc(it.createdAt()))
        .param("at", utc(at))
        .update();
  }

  @Override
  public void updateBody(UUID id, String body, long sourceVersion) {
    jdbc.sql(
            """
            update worker.search_entries
            set body = :body, source_version = :version, updated_at = now()
            where id = :id and source_version < :version
            """)
        .param("body", body)
        .param("version", sourceVersion)
        .param("id", id)
        .update();
  }

  @Override
  public void remove(UUID id, Instant at) {
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(cast(:id as text), 0))")
        .param("id", id)
        .query((row, number) -> 0)
        .list();
    jdbc.sql(
            """
            insert into worker.search_removals (id, removed_at) values (:id, :at)
            on conflict (id) do update
              set removed_at = greatest(search_removals.removed_at, excluded.removed_at)
            """)
        .param("id", id)
        .param("at", utc(at))
        .update();
    jdbc.sql(
            """
            delete from worker.search_entries
            where id = :id or container_id = :id or workspace_id = :id
            """)
        .param("id", id)
        .update();
  }

  /**
   * Full-text hits rank above those of which only the title looks like the text: their rank is over
   * 1, and similarity never is. Ranks the newest matches only, or a common word would mean ranking
   * most of the index. Makes snippets for the page only, because that is slow too.
   */
  @Override
  @Transactional(readOnly = true)
  public List<Hit> search(Query query) {
    // Otherwise PostgreSQL reuses one plan for all searches, and works out the text for every row.
    jdbc.sql("select set_config('plan_cache_mode', 'force_custom_plan', true)")
        .query(String.class)
        .single();
    var params = new HashMap<String, Object>();
    var filters = filters(query, params);
    params.put("text", query.text().value());
    params.put("like", "%" + query.text().value().replaceAll("([\\\\%_])", "\\\\$1") + "%");
    params.put("limit", query.limit());
    params.put("headline", HEADLINE);
    var next = "";
    if (query.after() != null) {
      next = "where (rank, created_at, id) < (:rank, :createdAt, :id)";
      params.put("rank", query.after().rank());
      params.put("createdAt", utc(query.after().createdAt()));
      params.put("id", query.after().id());
    }
    var title = query.text().value().length() < SHORT ? TITLE_FOR_SHORT_TEXT : TITLE;
    var sql =
        SEARCH
            .replace("/*filters*/", filters)
            .replace("/*title*/", title)
            .replace("/*next*/", next);
    return jdbc.sql(sql).params(params).query(JdbcSearchIndex::hit).list();
  }

  private static String filters(Query query, Map<String, Object> params) {
    var sql = new StringBuilder("workspace_id = :workspace and container_id = any(:containers)");
    params.put("workspace", query.workspaceId());
    params.put("containers", query.containers().toArray(UUID[]::new));
    if (query.kind() != null) {
      sql.append(" and kind = :kind");
      params.put("kind", query.kind().name());
    }
    if (query.authorId() != null) {
      sql.append(" and author_id = :author");
      params.put("author", query.authorId());
    }
    if (query.createdBefore() != null) {
      sql.append(" and created_at < :before");
      params.put("before", utc(query.createdBefore()));
    }
    if (query.createdAfter() != null) {
      sql.append(" and created_at > :after");
      params.put("after", utc(query.createdAfter()));
    }
    return sql.toString();
  }

  private static Hit hit(ResultSet row, int number) throws SQLException {
    var id = row.getObject("id", UUID.class);
    var createdAt = row.getObject("created_at", OffsetDateTime.class).toInstant();
    return new Hit(
        new SearchHitView(
            row.getString("kind"),
            id,
            row.getObject("container_id", UUID.class),
            row.getString("title"),
            null,
            row.getObject("author_id", UUID.class),
            createdAt),
        row.getString("snippet"),
        new SearchPosition(row.getBigDecimal("rank"), createdAt, id));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
