package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelMemberRecord;
import com.schippernaasttilde.collab.messaging.application.port.out.ChannelMemberRecords;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcChannelMemberRecords implements ChannelMemberRecords {

  private final JdbcClient jdbc;

  JdbcChannelMemberRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<ChannelMemberRecord> find(UUID channelId, UUID userId) {
    return jdbc.sql(
            """
            select user_id, role, muted from messaging.channel_members
            where channel_id = :channel and user_id = :user
            """)
        .param("channel", channelId)
        .param("user", userId)
        .query(JdbcChannelMemberRecords::member)
        .optional();
  }

  @Override
  public List<ChannelMemberRecord> findAll(UUID channelId) {
    return jdbc.sql(
            """
            select user_id, role, muted from messaging.channel_members
            where channel_id = :channel order by joined_at, user_id
            """)
        .param("channel", channelId)
        .query(JdbcChannelMemberRecords::member)
        .list();
  }

  private static ChannelMemberRecord member(ResultSet row, int number) throws SQLException {
    return new ChannelMemberRecord(
        Rows.uuid(row, "user_id"),
        ChannelView.Role.valueOf(row.getString("role")),
        row.getBoolean("muted"));
  }

  @Override
  public boolean hasOwner(UUID channelId) {
    return !owners(channelId).isEmpty();
  }

  @Override
  public boolean isOnlyOwner(UUID channelId, UUID userId) {
    return owners(channelId).equals(List.of(userId));
  }

  private List<UUID> owners(UUID channelId) {
    return jdbc.sql(
            """
            select user_id from messaging.channel_members
            where channel_id = :channel and role = 'OWNER'
            """)
        .param("channel", channelId)
        .query(UUID.class)
        .list();
  }

  @Override
  public List<UUID> add(
      UUID channelId,
      UUID workspaceId,
      Collection<UUID> users,
      ChannelView.Role role,
      Instant now) {
    if (users.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            insert into messaging.channel_members
              (channel_id, user_id, workspace_id, role, last_read_message_id, joined_at)
            select :channel, joining.id, :workspace, :role,
                   (select id from messaging.messages
                    where channel_id = :channel and thread_root_id is null
                    order by id desc limit 1),
                   :now
            from unnest(:users) as joining (id)
            on conflict do nothing
            returning user_id
            """)
        .param("channel", channelId)
        .param("workspace", workspaceId)
        .param("role", role.name())
        .param("now", Rows.utc(now))
        .param("users", users.toArray(UUID[]::new))
        .query(UUID.class)
        .list();
  }

  @Override
  public void changeRole(UUID channelId, UUID userId, ChannelView.Role role) {
    jdbc.sql(
            """
            update messaging.channel_members set role = :role
            where channel_id = :channel and user_id = :user
            """)
        .param("role", role.name())
        .param("channel", channelId)
        .param("user", userId)
        .update();
  }

  @Override
  public void mute(UUID channelId, UUID userId, boolean muted) {
    jdbc.sql(
            """
            update messaging.channel_members set muted = :muted
            where channel_id = :channel and user_id = :user
            """)
        .param("muted", muted)
        .param("channel", channelId)
        .param("user", userId)
        .update();
  }

  @Override
  public void remove(UUID channelId, UUID userId) {
    jdbc.sql(
            """
            delete from messaging.channel_members where channel_id = :channel and user_id = :user
            """)
        .param("channel", channelId)
        .param("user", userId)
        .update();
  }

  @Override
  public List<UUID> removeFromWorkspace(UUID userId, UUID workspaceId, Instant before) {
    return jdbc.sql(
            """
            delete from messaging.channel_members
            where user_id = :user and workspace_id = :workspace and joined_at <= :before
            returning channel_id
            """)
        .param("user", userId)
        .param("workspace", workspaceId)
        .param("before", Rows.utc(before))
        .query(UUID.class)
        .list();
  }

  @Override
  public void markRead(UUID channelId, UUID userId, UUID lastRead) {
    jdbc.sql(
            """
            update messaging.channel_members set last_read_message_id = :lastRead
            where channel_id = :channel and user_id = :user
              and (last_read_message_id is null or last_read_message_id < :lastRead)
            """)
        .param("lastRead", lastRead)
        .param("channel", channelId)
        .param("user", userId)
        .update();
  }
}
