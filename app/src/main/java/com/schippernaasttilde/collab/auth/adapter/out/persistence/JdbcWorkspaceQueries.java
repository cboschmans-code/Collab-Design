package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.DeletedWorkspaceView;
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
  public List<DeletedWorkspaceView> deletedWorkspacesOf(UUID ownerId, Instant deletedAfter) {
    return jdbc.sql(
            """
            select w.id, w.name, w.slug, w.deleted_at,
              (select u.display_name from auth.audit_log a join auth.users u on u.id = a.actor_id
               where a.workspace_id = w.id and a.action = 'WORKSPACE_DELETED'
               order by a.created_at desc limit 1) as deleted_by
            from auth.workspaces w
            join auth.workspace_members m on m.workspace_id = w.id
            where m.user_id = :ownerId and m.role = 'OWNER' and w.deleted_at > :deletedAfter
            order by w.deleted_at desc, w.id
            """)
        .param("ownerId", ownerId)
        .param("deletedAfter", Rows.utc(deletedAfter))
        .query((row, number) ->
            new DeletedWorkspaceView(
                row.getObject("id", UUID.class),
                row.getString("name"),
                row.getString("slug"),
                Rows.instant(row, "deleted_at"),
                row.getString("deleted_by")))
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
