package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.AuditLog;
import com.schippernaasttilde.collab.auth.application.port.out.AuditQueries;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
class JdbcAuditLog implements AuditLog, AuditQueries {

  private static final TypeReference<Map<String, String>> DETAILS = new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcAuditLog(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void record(UUID workspaceId, AuditEntryView entry) {
    jdbc.sql(
            """
            insert into auth.audit_log
              (id, workspace_id, actor_id, action, target_id, details, created_at)
            values
              (:id, :workspaceId, :actorId, :action, :targetId, cast(:details as jsonb), :createdAt)
            """)
        .param("id", entry.id())
        .param("workspaceId", workspaceId)
        .param("actorId", entry.actorId(), Types.OTHER)
        .param("action", entry.action())
        .param("targetId", entry.targetId(), Types.OTHER)
        .param("details", json.writeValueAsString(entry.details()))
        .param("createdAt", Rows.utc(entry.createdAt()))
        .update();
  }

  @Override
  public List<AuditEntryView> entries(UUID workspaceId, String action, UUID before, int limit) {
    var older =
        before == null
            ? ""
            : """
            and (created_at, id) <
              (select last.created_at, last.id from auth.audit_log last where last.id = :before)
            """;
    var statement =
        jdbc.sql(
                """
                select id, action, actor_id, target_id, details, created_at
                from auth.audit_log
                where workspace_id = :workspaceId
                  and (cast(:action as text) is null or action = :action)
                """
                    + older
                    + "order by created_at desc, id desc limit :limit")
            .param("workspaceId", workspaceId)
            .param("action", action)
            .param("limit", limit);
    return (before == null ? statement : statement.param("before", before))
        .query((row, number) ->
            new AuditEntryView(
                row.getObject("id", UUID.class),
                row.getString("action"),
                row.getObject("actor_id", UUID.class),
                row.getObject("target_id", UUID.class),
                json.readValue(row.getString("details"), DETAILS),
                Rows.instant(row, "created_at")))
        .list();
  }
}
