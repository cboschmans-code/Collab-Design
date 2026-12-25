package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcAssetQueries implements AssetQueries {

  private final JdbcClient jdbc;

  JdbcAssetQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public long usedBytes(UUID workspaceId) {
    return jdbc.sql(
            """
            select coalesce(sum(size_bytes), 0)
            from assets.assets
            where workspace_id = :workspaceId and status <> 'DELETED'
            """)
        .param("workspaceId", workspaceId)
        .query(Long.class)
        .single();
  }

  /** An asset does not change while it is being scanned, so updated_at is when that started. */
  @Override
  public List<UUID> scanningSince(Instant before, int limit) {
    return ids(
        """
        select id from assets.assets
        where status = 'SCANNING' and updated_at < :before order by updated_at limit :limit
        """,
        before,
        limit);
  }

  @Override
  public List<UUID> pendingSince(Instant before, int limit) {
    return ids(
        """
        select id from assets.assets
        where status = 'PENDING_UPLOAD' and created_at < :before order by created_at limit :limit
        """,
        before,
        limit);
  }

  private List<UUID> ids(String sql, Instant before, int limit) {
    return jdbc.sql(sql)
        .param("before", before.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query(UUID.class)
        .list();
  }
}
