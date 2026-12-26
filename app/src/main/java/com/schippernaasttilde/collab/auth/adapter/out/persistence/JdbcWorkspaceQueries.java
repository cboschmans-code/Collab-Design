package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcWorkspaceQueries implements WorkspaceQueries {

  private final JdbcClient jdbc;

  JdbcWorkspaceQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<WorkspaceView> workspacesOf(UUID userId) {
    return jdbc.sql(
            """
            select w.id, w.name, w.slug, m.role, w.legal_hold
            from auth.workspaces w
            join auth.workspace_members m on m.workspace_id = w.id
            where m.user_id = :userId and w.deleted_at is null
            order by lower(w.name), w.id
            """)
        .param("userId", userId)
        .query((row, number) ->
            new WorkspaceView(
                row.getObject("id", UUID.class),
                row.getString("name"),
                row.getString("slug"),
                WorkspaceRole.valueOf(row.getString("role")),
                row.getBoolean("legal_hold")))
        .list();
  }

  @Override
  public boolean isUnderLegalHold(UUID workspaceId) {
    return jdbc.sql("select legal_hold from auth.workspaces where id = :id")
        .param("id", workspaceId)
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  @Override
  public Optional<String> slugOf(UUID workspaceId) {
    return jdbc.sql("select slug from auth.workspaces where id = ? and deleted_at is null")
        .param(workspaceId)
        .query(String.class)
        .optional();
  }

  @Override
  public List<InvitationView> pendingInvitations(UUID workspaceId, Instant now) {
    return jdbc.sql(
            """
            select id, email, role, invited_by, expires_at
            from auth.invitations
            where workspace_id = :workspaceId and accepted_at is null and revoked_at is null
              and expires_at > :now
            order by email
            """)
        .param("workspaceId", workspaceId)
        .param("now", Rows.utc(now))
        .query((row, number) ->
            new InvitationView(
                row.getObject("id", UUID.class),
                row.getString("email"),
                WorkspaceRole.valueOf(row.getString("role")),
                row.getObject("invited_by", UUID.class),
                Rows.instant(row, "expires_at")))
        .list();
  }
}
