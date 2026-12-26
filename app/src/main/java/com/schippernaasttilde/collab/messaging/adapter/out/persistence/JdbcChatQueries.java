package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.ChannelDirectory.ChannelName;
import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.application.view.MessageView.ReactionView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcChatQueries implements ChatQueries {

  /** Counting stops at 99: a channel can have many thousands of unread messages. */
  private static final String CHANNELS =
      """
      select c.id, c.workspace_id, c.kind, c.name, c.topic, c.visibility, c.archived_at,
             c.last_message_at, me.role, me.muted, me.last_read_message_id,
             (select count(*) from messaging.channel_members where channel_id = c.id) as members,
             case when c.kind = 'DM' then array(
               select user_id from messaging.channel_members
               where channel_id = c.id order by user_id) end as dm_user_ids,
             (select count(*) from (
               select 1 from messaging.messages m
               where m.channel_id = c.id and m.thread_root_id is null
                 and (me.last_read_message_id is null or m.id > me.last_read_message_id)
                 and m.author_id <> :viewer and m.deleted_at is null
                 and me.user_id is not null limit 99) unread) as unread,
             (select count(*) from (
               select 1 from messaging.messages m
               where m.channel_id = c.id and m.thread_root_id is null
                 and (me.last_read_message_id is null or m.id > me.last_read_message_id)
                 and m.author_id <> :viewer and m.deleted_at is null
                 and (m.mentions_everyone and not me.muted or :viewer = any(m.mentions))
                 and me.user_id is not null limit 99) mentioned) as mentioned
      from messaging.channels c
      left join messaging.channel_members me on me.channel_id = c.id and me.user_id = :viewer
      """;

  private static final String MESSAGES = "select m.* from messaging.messages m where ";

  private record Reactions(UUID messageId, ReactionView view) {}

  private record Participants(UUID rootId, List<UUID> userIds) {}

  private final JdbcClient jdbc;

  JdbcChatQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ChannelView> joinedChannels(UUID viewer, UUID workspaceId) {
    return jdbc.sql(
            CHANNELS
                + """
                where c.workspace_id = :workspace and me.user_id is not null
                order by c.kind, c.name, c.last_message_at desc nulls last, c.id
                """)
        .param("viewer", viewer)
        .param("workspace", workspaceId)
        .query(JdbcChatQueries::channel)
        .list();
  }

  @Override
  public List<ChannelView> joinableChannels(UUID viewer, UUID workspaceId) {
    return jdbc.sql(
            CHANNELS
                + """
                where c.workspace_id = :workspace and me.user_id is null
                  and c.visibility = 'PUBLIC' and c.archived_at is null
                order by c.name
                """)
        .param("viewer", viewer)
        .param("workspace", workspaceId)
        .query(JdbcChatQueries::channel)
        .list();
  }

  @Override
  public ChannelView channel(UUID viewer, UUID channelId) {
    return jdbc.sql(CHANNELS + "where c.id = :id")
        .param("viewer", viewer)
        .param("id", channelId)
        .query(JdbcChatQueries::channel)
        .single();
  }

  private static ChannelView channel(ResultSet row, int number) throws SQLException {
    var role = row.getString("role");
    return new ChannelView(
        Rows.uuid(row, "id"),
        Rows.uuid(row, "workspace_id"),
        row.getString("kind").equals("DM"),
        row.getString("name"),
        row.getString("topic"),
        ChannelVisibility.valueOf(row.getString("visibility")),
        row.getObject("archived_at") != null,
        row.getInt("members"),
        Rows.instant(row, "last_message_at"),
        Rows.uuids(row, "dm_user_ids"),
        role == null
            ? null
            : new ChannelView.Membership(
                ChannelView.Role.valueOf(role),
                row.getBoolean("muted"),
                Rows.uuid(row, "last_read_message_id"),
                row.getInt("unread"),
                row.getInt("mentioned")));
  }

  @Override
  public Set<UUID> channelIds(UUID viewer, UUID workspaceId, boolean includePublic) {
    return new LinkedHashSet<>(
        jdbc.sql(
                """
                select channel_id from messaging.channel_members
                where user_id = :viewer and workspace_id = :workspace
                union
                select id from messaging.channels
                where workspace_id = :workspace and visibility = 'PUBLIC' and :includePublic
                """)
            .param("viewer", viewer)
            .param("workspace", workspaceId)
            .param("includePublic", includePublic)
            .query(UUID.class)
            .list());
  }

  @Override
  public Set<UUID> joinedChannelIds(UUID viewer, Collection<UUID> workspaceIds) {
    return new LinkedHashSet<>(
        jdbc.sql(
                """
                select channel_id from messaging.channel_members
                where user_id = :viewer and workspace_id = any(:workspaces)
                """)
            .param("viewer", viewer)
            .param("workspaces", workspaceIds.toArray(UUID[]::new))
            .query(UUID.class)
            .list());
  }

  @Override
  public Optional<ChannelName> nameOf(UUID channelId) {
    return jdbc.sql("select workspace_id, name, kind from messaging.channels where id = ?")
        .param(channelId)
        .query((row, number) ->
            new ChannelName(
                Rows.uuid(row, "workspace_id"),
                row.getString("name"),
                row.getString("kind").equals("DM")))
        .optional();
  }

  @Override
  public boolean shareChannels(UUID viewer, UUID workspaceId, Set<UUID> others) {
    return jdbc.sql(
                """
                select count(distinct other.user_id)
                from messaging.channel_members me
                join messaging.channels c on c.id = me.channel_id and c.kind = 'CHANNEL'
                join messaging.channel_members other on other.channel_id = c.id
                where me.user_id = :viewer and me.workspace_id = :workspace
                  and other.user_id = any(:others)
                """)
            .param("viewer", viewer)
            .param("workspace", workspaceId)
            .param("others", others.toArray(UUID[]::new))
            .query(Integer.class)
            .single()
        == others.size();
  }

  @Override
  public List<ChannelMemberView> members(UUID channelId, MemberPosition after, int limit) {
    var from = after == null ? new MemberPosition(Instant.EPOCH, new UUID(0, 0)) : after;
    return jdbc.sql(
            """
            select user_id, role, joined_at from messaging.channel_members
            where channel_id = :channel and (joined_at, user_id) > (:joinedAt, :user)
            order by joined_at, user_id limit :limit
            """)
        .param("channel", channelId)
        .param("joinedAt", Rows.utc(from.joinedAt()))
        .param("user", from.userId())
        .param("limit", limit)
        .query((row, number) ->
            new ChannelMemberView(
                Rows.uuid(row, "user_id"),
                ChannelView.Role.valueOf(row.getString("role")),
                Rows.instant(row, "joined_at")))
        .list();
  }

  @Override
  public MessageView message(UUID viewer, UUID messageId) {
    return messages(viewer, MESSAGES + "m.id = :id", Map.of("id", messageId)).getFirst();
  }

  @Override
  public List<MessageView> older(
      UUID viewer, UUID channelId, UUID than, boolean inclusive, int limit) {
    var params = new HashMap<String, Object>(Map.of("channel", channelId, "limit", limit));
    var position = "";
    if (than != null) {
      params.put("than", than);
      position = inclusive ? "and m.id <= :than " : "and m.id < :than ";
    }
    return messages(
        viewer,
        MESSAGES
            + "m.channel_id = :channel and m.thread_root_id is null "
            + position
            + "order by m.id desc limit :limit",
        params);
  }

  @Override
  public List<MessageView> newer(UUID viewer, UUID channelId, UUID than, int limit) {
    return messages(
        viewer,
        MESSAGES
            + """
            m.channel_id = :channel and m.thread_root_id is null and m.id > :than
            order by m.id limit :limit
            """,
        Map.of("channel", channelId, "than", than, "limit", limit));
  }

  @Override
  public List<MessageView> replies(UUID viewer, UUID rootId, UUID after, int limit) {
    return messages(
        viewer,
        MESSAGES + "m.thread_root_id = :root and m.id > :after order by m.id limit :limit",
        Map.of("root", rootId, "after", after == null ? new UUID(0, 0) : after, "limit", limit));
  }

  private List<MessageView> messages(UUID viewer, String sql, Map<String, Object> params) {
    var found = jdbc.sql(sql).params(params).query(JdbcChatQueries::message).list();
    if (found.isEmpty()) {
      return found;
    }
    var ids = found.stream().map(MessageView::id).toArray(UUID[]::new);
    var reactions = reactions(viewer, ids);
    var participants = participants(ids);
    return found.stream()
        .map(it ->
            with(
                it,
                it.deleted() ? List.of() : reactions.getOrDefault(it.id(), List.of()),
                participants.getOrDefault(it.id(), List.of())))
        .toList();
  }

  private Map<UUID, List<ReactionView>> reactions(UUID viewer, UUID[] ids) {
    return jdbc
        .sql(
            """
            select message_id, emoji, count(*) as total, bool_or(user_id = :viewer) as mine,
                   (array_agg(user_id order by created_at, user_id))[1\\:20] as user_ids
            from messaging.reactions where message_id = any(:ids)
            group by message_id, emoji order by min(created_at), emoji
            """)
        .param("viewer", viewer)
        .param("ids", ids)
        .query((row, number) ->
            new Reactions(
                Rows.uuid(row, "message_id"),
                new ReactionView(
                    row.getString("emoji"),
                    row.getInt("total"),
                    Rows.uuids(row, "user_ids"),
                    row.getBoolean("mine"))))
        .list()
        .stream()
        .collect(
            java.util.stream.Collectors.groupingBy(
                Reactions::messageId,
                java.util.stream.Collectors.mapping(
                    Reactions::view, java.util.stream.Collectors.toList())));
  }

  private Map<UUID, List<UUID>> participants(UUID[] ids) {
    return jdbc
        .sql(
            """
            select root_id, (array_agg(user_id order by joined_at, user_id))[1\\:5] as user_ids
            from messaging.thread_participants where root_id = any(:ids) group by root_id
            """)
        .param("ids", ids)
        .query((row, number) ->
            new Participants(Rows.uuid(row, "root_id"), Rows.uuids(row, "user_ids")))
        .list()
        .stream()
        .collect(java.util.stream.Collectors.toMap(Participants::rootId, Participants::userIds));
  }

  private static MessageView message(ResultSet row, int number) throws SQLException {
    var deleted = row.getObject("deleted_at") != null;
    return new MessageView(
        Rows.uuid(row, "id"),
        Rows.uuid(row, "channel_id"),
        Rows.uuid(row, "thread_root_id"),
        Rows.uuid(row, "author_id"),
        Rows.uuid(row, "client_id"),
        deleted ? "" : row.getString("text"),
        deleted ? List.of() : Rows.uuids(row, "mentions"),
        !deleted && row.getBoolean("mentions_everyone"),
        deleted ? List.of() : Rows.uuids(row, "asset_ids"),
        row.getInt("reply_count"),
        Rows.instant(row, "last_reply_at"),
        List.of(),
        List.of(),
        deleted,
        Rows.instant(row, "created_at"),
        Rows.instant(row, "edited_at"));
  }

  private static MessageView with(
      MessageView it, List<ReactionView> reactions, List<UUID> participants) {
    return new MessageView(
        it.id(),
        it.channelId(),
        it.threadRootId(),
        it.authorId(),
        it.clientId(),
        it.text(),
        it.mentions(),
        it.mentionsEveryone(),
        it.assetIds(),
        it.replyCount(),
        it.lastReplyAt(),
        participants,
        reactions,
        it.deleted(),
        it.createdAt(),
        it.editedAt());
  }
}
