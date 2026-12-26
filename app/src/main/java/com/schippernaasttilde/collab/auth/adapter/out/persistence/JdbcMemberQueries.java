package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcMemberQueries implements MemberQueries {

  private final JdbcClient jdbc;

  JdbcMemberQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(UserId userId) {
    var roles = new HashMap<UUID, WorkspaceRole>();
    jdbc.sql(
            """
            select m.workspace_id, m.role
            from auth.workspace_members m
            join auth.workspaces w on w.id = m.workspace_id
            where m.user_id = :userId and w.deleted_at is null
            """)
        .param("userId", userId.value())
        .query(row -> {
          roles.put(
              row.getObject("workspace_id", UUID.class),
              WorkspaceRole.valueOf(row.getString("role")));
        });
    return roles;
  }

  @Override
  public Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId) {
    return jdbc.sql(
            """
            select m.role
            from auth.workspace_members m
            join auth.workspaces w on w.id = m.workspace_id
            where m.workspace_id = :workspaceId and m.user_id = :userId and w.deleted_at is null
            """)
        .param("workspaceId", workspaceId)
        .param("userId", userId)
        .query(String.class)
        .optional()
        .map(WorkspaceRole::valueOf);
  }

  @Override
  public Map<UUID, WorkspaceRole> rolesOf(Collection<UUID> userIds, UUID workspaceId) {
    var roles = new HashMap<UUID, WorkspaceRole>();
    jdbc.sql(
            """
            select m.user_id, m.role
            from auth.workspace_members m
            join auth.workspaces w on w.id = m.workspace_id
            where m.workspace_id = :workspaceId and w.deleted_at is null
              and m.user_id = any(:userIds)
            """)
        .param("workspaceId", workspaceId)
        .param("userIds", userIds.toArray(UUID[]::new))
        .query(row -> {
          roles.put(
              row.getObject("user_id", UUID.class), WorkspaceRole.valueOf(row.getString("role")));
        });
    return roles;
  }

  @Override
  public List<UUID> memberIds(UUID workspaceId) {
    return jdbc.sql(
            """
            select m.user_id
            from auth.workspace_members m
            join auth.workspaces w on w.id = m.workspace_id
            where m.workspace_id = :workspaceId and w.deleted_at is null
            """)
        .param("workspaceId", workspaceId)
        .query(UUID.class)
        .list();
  }

  @Override
  public List<UUID> memberIdsEvenIfDeleted(UUID workspaceId) {
    return jdbc.sql("select user_id from auth.workspace_members where workspace_id = ?")
        .param(workspaceId)
        .query(UUID.class)
        .list();
  }

  @Override
  public List<MemberView> members(UUID workspaceId, String query, UUID after, int limit) {
    var sql = new StringBuilder("select " + Rows.USER_COLUMNS);
    sql.append(
        """
        , m.role, m.joined_at
        from auth.workspace_members m
        join auth.users u on u.id = m.user_id
        where m.workspace_id = :workspaceId
        """);
    if (query != null) {
      sql.append(
          """
          and (starts_with(lower(u.display_name), lower(:query))
            or starts_with(lower(u.email::text), lower(:query)))
          """);
    }
    if (after != null) {
      sql.append(
          """
          and (lower(u.display_name), u.id) >
            (select lower(last.display_name), last.id from auth.users last where last.id = :after)
          """);
    }
    sql.append("order by lower(u.display_name), u.id limit :limit");
    var statement =
        jdbc.sql(sql.toString()).param("workspaceId", workspaceId).param("limit", limit);
    if (query != null) {
      statement = statement.param("query", query);
    }
    if (after != null) {
      statement = statement.param("after", after);
    }
    return statement
        .query((row, number) ->
            new MemberView(
                Rows.user(row, number),
                WorkspaceRole.valueOf(row.getString("role")),
                Rows.instant(row, "joined_at")))
        .list();
  }

  @Override
  public List<UserSummary> users(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql("select " + Rows.USER_COLUMNS + " from auth.users u where u.id in (:ids)")
        .param("ids", ids)
        .query(Rows::user)
        .list();
  }

  @Override
  public boolean shareWorkspace(UUID userId, UUID otherUserId) {
    return jdbc.sql(
            """
            select exists (
              select 1
              from auth.workspace_members mine
              join auth.workspace_members theirs on theirs.workspace_id = mine.workspace_id
              join auth.workspaces w on w.id = mine.workspace_id
              where mine.user_id = :userId and theirs.user_id = :otherUserId
                and w.deleted_at is null)
            """)
        .param("userId", userId)
        .param("otherUserId", otherUserId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public List<UserSummary> usersSharingAWorkspace(UUID callerId, Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            "select "
                + Rows.USER_COLUMNS
                + """
                 from auth.users u
                where u.id in (:ids) and (u.id = :callerId or exists (
                  select 1
                  from auth.workspace_members theirs
                  join auth.workspace_members mine on mine.workspace_id = theirs.workspace_id
                  join auth.workspaces w on w.id = mine.workspace_id
                  where theirs.user_id = u.id and mine.user_id = :callerId
                    and w.deleted_at is null))
                """)
        .param("ids", ids)
        .param("callerId", callerId)
        .query(Rows::user)
        .list();
  }
}
