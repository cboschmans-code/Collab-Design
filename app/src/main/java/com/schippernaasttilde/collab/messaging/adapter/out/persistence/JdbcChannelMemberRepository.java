package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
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
class JdbcChannelMemberRepository implements ChannelMemberRepository {

  private final JdbcClient jdbc;

  JdbcChannelMemberRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<ChannelMember> find(ChannelId channelId, UserId userId) {
    return jdbc.sql(
            """
            select user_id, role, muted from messaging.channel_members
            where channel_id = :channel and user_id = :user
            """)
        .param("channel", channelId.value())
        .param("user", userId.value())
        .query(JdbcChannelMemberRepository::member)
        .optional();
  }

  @Override
  public List<ChannelMember> findAll(ChannelId channelId) {
    return jdbc.sql(
            """
            select user_id, role, muted from messaging.channel_members
            where channel_id = :channel order by joined_at, user_id
            """)
        .param("channel", channelId.value())
        .query(JdbcChannelMemberRepository::member)
        .list();
  }

  private static ChannelMember member(ResultSet row, int number) throws SQLException {
    return new ChannelMember(
        new UserId(Rows.uuid(row, "user_id")),
        ChannelRole.valueOf(row.getString("role")),
        row.getBoolean("muted"));
  }

  @Override
  public boolean hasOwner(ChannelId channelId) {
    return !owners(channelId).isEmpty();
  }

  @Override
  public boolean isOnlyOwner(ChannelId channelId, UserId userId) {
    return owners(channelId).equals(List.of(userId.value()));
  }

  private List<UUID> owners(ChannelId channelId) {
    return jdbc.sql(
            """
            select user_id from messaging.channel_members
            where channel_id = :channel and role = 'OWNER'
            """)
        .param("channel", channelId.value())
        .query(UUID.class)
        .list();
  }

  @Override
  public List<UserId> add(
      Channel channel, Collection<UserId> users, ChannelRole role, Instant now) {
    if (users.isEmpty()) {
      return List.of();
    }
    return jdbc
        .sql(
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
        .param("channel", channel.id().value())
        .param("workspace", channel.workspaceId().value())
        .param("role", role.name())
        .param("now", Rows.utc(now))
        .param("users", users.stream().map(UserId::value).toArray(UUID[]::new))
        .query(UUID.class)
        .list()
        .stream()
        .map(UserId::new)
        .toList();
  }

  @Override
  public void changeRole(ChannelId channelId, UserId userId, ChannelRole role) {
    jdbc.sql(
            """
            update messaging.channel_members set role = :role
            where channel_id = :channel and user_id = :user
            """)
        .param("role", role.name())
        .param("channel", channelId.value())
        .param("user", userId.value())
        .update();
  }

  @Override
  public void mute(ChannelId channelId, UserId userId, boolean muted) {
    jdbc.sql(
            """
            update messaging.channel_members set muted = :muted
            where channel_id = :channel and user_id = :user
            """)
        .param("muted", muted)
        .param("channel", channelId.value())
        .param("user", userId.value())
        .update();
  }

  @Override
  public void remove(ChannelId channelId, UserId userId) {
    jdbc.sql(
            """
            delete from messaging.channel_members where channel_id = :channel and user_id = :user
            """)
        .param("channel", channelId.value())
        .param("user", userId.value())
        .update();
  }

  @Override
  public List<ChannelId> removeFromWorkspace(
      UserId userId, WorkspaceId workspaceId, Instant before) {
    return jdbc
        .sql(
            """
            delete from messaging.channel_members
            where user_id = :user and workspace_id = :workspace and joined_at <= :before
            returning channel_id
            """)
        .param("user", userId.value())
        .param("workspace", workspaceId.value())
        .param("before", Rows.utc(before))
        .query(UUID.class)
        .list()
        .stream()
        .map(ChannelId::new)
        .toList();
  }

  @Override
  public void markRead(ChannelId channelId, UserId userId, MessageId lastRead) {
    jdbc.sql(
            """
            update messaging.channel_members set last_read_message_id = :lastRead
            where channel_id = :channel and user_id = :user
              and (last_read_message_id is null or last_read_message_id < :lastRead)
            """)
        .param("lastRead", lastRead.value())
        .param("channel", channelId.value())
        .param("user", userId.value())
        .update();
  }
}
