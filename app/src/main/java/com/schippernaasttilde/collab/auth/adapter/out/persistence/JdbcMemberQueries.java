package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.MemberQueries;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.HashMap;
import java.util.Map;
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
}
