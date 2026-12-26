package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.WorkspacePurge;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcWorkspacePurge implements WorkspacePurge {

  private final JdbcClient jdbc;

  JdbcWorkspacePurge(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> underLegalHold() {
    return jdbc.sql("select id from auth.workspaces where legal_hold").query(UUID.class).set();
  }

  @Override
  public List<UUID> deletedBefore(Instant cutoff) {
    return jdbc.sql(
            """
            select id from auth.workspaces
            where deleted_at < :cutoff and not legal_hold order by deleted_at
            """)
        .param("cutoff", Rows.utc(cutoff))
        .query(UUID.class)
        .list();
  }

  @Override
  public void purge(UUID workspaceId) {
    var deleted =
        jdbc.sql(
                """
                select id from auth.workspaces
                where id = ? and deleted_at is not null and not legal_hold for update
                """)
            .param(workspaceId)
            .query(UUID.class)
            .optional();
    if (deleted.isEmpty()) {
      return;
    }
    for (var table : List.of("invitations", "workspace_members", "audit_log")) {
      jdbc.sql("delete from auth." + table + " where workspace_id = ?").param(workspaceId).update();
    }
    jdbc.sql("delete from auth.workspaces where id = ?").param(workspaceId).update();
  }
}
