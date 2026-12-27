package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.CanvasSettings;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcCanvasSettings implements CanvasSettings {

  private final JdbcClient jdbc;

  JdbcCanvasSettings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Boolean> collaborationEnabled(UUID workspaceId) {
    return jdbc.sql(
            "select collaboration_enabled from canvas.workspace_settings where workspace_id = ?")
        .param(workspaceId)
        .query(Boolean.class)
        .optional();
  }

  @Override
  public void setCollaboration(UUID workspaceId, boolean enabled, UUID by, Instant now) {
    jdbc.sql(
            """
            insert into canvas.workspace_settings
              (workspace_id, collaboration_enabled, updated_by, updated_at)
            values (:workspace, :enabled, :by, :now)
            on conflict (workspace_id) do update
              set collaboration_enabled = excluded.collaboration_enabled,
                  updated_by = excluded.updated_by, updated_at = excluded.updated_at
            """)
        .param("workspace", workspaceId)
        .param("enabled", enabled)
        .param("by", by)
        .param("now", Rows.utc(now))
        .update();
  }
}
