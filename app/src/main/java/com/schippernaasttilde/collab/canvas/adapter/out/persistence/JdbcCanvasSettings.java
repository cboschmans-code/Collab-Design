package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.CanvasSettings;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcCanvasSettings implements CanvasSettings {

  private final JdbcClient jdbc;

  JdbcCanvasSettings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Boolean> collaborationEnabled(WorkspaceId workspaceId) {
    return jdbc.sql(
            "select collaboration_enabled from canvas.workspace_settings where workspace_id = ?")
        .param(workspaceId.value())
        .query(Boolean.class)
        .optional();
  }

  @Override
  public void setCollaboration(WorkspaceId workspaceId, boolean enabled, UserId by, Instant now) {
    jdbc.sql(
            """
            insert into canvas.workspace_settings
              (workspace_id, collaboration_enabled, updated_by, updated_at)
            values (:workspace, :enabled, :by, :now)
            on conflict (workspace_id) do update
              set collaboration_enabled = excluded.collaboration_enabled,
                  updated_by = excluded.updated_by, updated_at = excluded.updated_at
            """)
        .param("workspace", workspaceId.value())
        .param("enabled", enabled)
        .param("by", by.value())
        .param("now", Rows.utc(now))
        .update();
  }
}
