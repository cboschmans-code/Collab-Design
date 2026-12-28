# Collab app – Messaging module

Dec 21, 2026

## Summary

The Messaging module runs chat: channels, DMs, threads, messages, reactions, read state and presence, delivered live over STOMP WebSockets. It is the `messaging` package of the Spring Modulith app, owns the `messaging` schema, and fans out live traffic across app instances through Redis pub/sub. Shared rules are in **Collab app – shared contracts and conventions**. Errors follow [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md).

## Responsibilities

- Channels (public, private), DMs (1:1 and group DMs of up to 9 people) and channel membership.
- Messages: send, edit, delete, threads (one level), reactions, @mentions, file attachments by asset id.
- Read state and unread counts per member per channel.
- Presence (online, away, offline) and typing indicators.
- Live delivery over STOMP, across every app instance.
- Publishing message events so the Worker can index them and send notifications.
- Answering access questions for other modules (`ChannelAccess`), and providing the AssetAccessPolicy bean for channel attachments.

## Non-goals

- Search queries and notification delivery (Worker).
- File storage (Assets); Messaging stores only asset ids.
- Message formatting beyond a Markdown subset rendered by the client (bold, italic, code, links, lists, quotes).
- Bots, slash commands, integrations and scheduled messages in v1.

## Dependencies

| Direction | Party | How | For |
| --- | --- | --- | --- |
| Calls | `auth` module API | In process | Workspace roles, user profiles, legal hold |
| Calls | `assets` module API | In process | Check attachments exist and belong to the workspace |
| Calls | PostgreSQL `messaging` schema | JPA, `JdbcClient` for reads | All chat data |
| Calls | Redis | Lettuce | Fan-out, presence, permission cache, rate limits |
| Publishes | Kafka `collab.messages.v1` | Modulith externalization | Message and channel events |
| Listens | `auth` events | `@ApplicationModuleListener` | `MemberRemoved`, `WorkspaceDeleted`, `WorkspaceRestored` |
| Called by | Web app | REST, STOMP | Everything chat |
| Called by | `worker module` | `ChannelAccess` API | Can a user read this channel? Who are its members? |

## Module API

```java
public interface ChannelAccess {
    boolean canRead(UUID userId, UUID channelId);
    boolean canPost(UUID userId, UUID channelId);
    Set<UUID> readableChannelIds(UUID userId, UUID workspaceId);   // cached 60 s
    List<UUID> memberIds(UUID channelId);
}

// For the titles of notifications; no access check
public interface ChannelDirectory {
    record ChannelName(String name, boolean dm) {}
    Optional<ChannelName> find(UUID channelId);
}

// Application events, @Externalized to collab.messages.v1 keyed by channelId
public record MessageCreated(UUID eventId, Instant occurredAt, UUID workspaceId, UUID messageId, UUID channelId, UUID threadRootId,
        UUID authorId, String text, List<UUID> mentionedUserIds,
        List<UUID> notifyUserIds, List<UUID> assetIds) {}
public record MessageEdited(UUID eventId, Instant occurredAt, UUID workspaceId, UUID messageId, UUID channelId, String text,
        List<UUID> mentionedUserIds, UUID actorId) {}
public record MessageDeleted(UUID eventId, Instant occurredAt, UUID workspaceId, UUID messageId, UUID channelId,
        UUID actorId) {}
public record ChannelChanged(UUID eventId, Instant occurredAt, UUID workspaceId, UUID channelId, String name,
        ChannelVisibility visibility, boolean archived, UUID actorId) {}
```

## Domain model and ports

### Aggregates

| Aggregate | Identity | Holds | Invariants |
| --- | --- | --- | --- |
| `Channel` | `ChannelId` | Workspace, kind (channel or DM), `ChannelName`, topic, visibility, DM key, archived | Name unique per workspace (repository check); DMs have no name, are private, and cannot be renamed or archived; an archived channel accepts no new messages |
| `ChannelMember` (a value, changed with SQL) | (`ChannelId`, `UserId`) | Role, last read message id, muted | Last read only moves forward; the last channel owner cannot leave a non-DM channel without handing over (workspace admins can always act) |
| `Message` | `MessageId` (UUIDv7) | Channel, thread root, author, `MessageText`, mentions, attachments, edited and deleted timestamps | Only the author edits, within the edit window; a deleted message cannot be edited; replies cannot have replies; text 1–40,000 chars, or empty when there are files |
| Reaction (only a row) | (`MessageId`, `Emoji`, `UserId`) | Created at | One reaction per user per emoji per message |

Sending also changes `channels.last_message_at`, and for a reply the root’s `reply_count`, `last_reply_at` and participants, in the same transaction. These are not part of the aggregates: they are changed with one SQL `update` each. With optimistic locking, people who post in the same channel or thread at the same moment would get a 409.

Value objects: `ChannelName`, `ChannelTopic`, `MessageText`, `Mention`, `Emoji`, `DmKey`, `ClientMessageId`, `PresenceStatus`.

The aggregates and value objects are created through `validateThenCreate`. Methods that an invariant can refuse, such as `message.edit(...)`, return `Either<MessagingError, Void>`.

There are no separate domain events. The services publish integration events for Kafka, and a `LiveEvent` (one record per type in the event envelope) for connected clients.

### Errors

Expected failures are one sealed hierarchy in `domain.error`. No error carries message text, because errors may be logged.

```java
public sealed interface MessagingError {
    sealed interface InvalidInput extends MessagingError {
        record InvalidChannelName() implements InvalidInput {}
        record InvalidTopic() implements InvalidInput {}
        record InvalidText(int length, int maxLength) implements InvalidInput {}
        record InvalidEmoji() implements InvalidInput {}
        record InvalidDmMembers(int count, int max) implements InvalidInput {}
    }
    record InvalidRequest(List<InvalidInput> errors) implements MessagingError {} // the failed Validation, as one Left
    record NotPermitted() implements MessagingError {}
    record WorkspaceNotFound() implements MessagingError {}  // also when the caller is not a member

    sealed interface ChannelError extends MessagingError {
        record ChannelNotFound(ChannelId id) implements ChannelError {}  // also when the caller may not see it
        record MemberNotFound() implements ChannelError {}
        record NameTaken(ChannelName name) implements ChannelError {}
        record Archived(ChannelId id) implements ChannelError {}
        record DmNotEditable(ChannelId id) implements ChannelError {}
        record LastChannelOwner(ChannelId id) implements ChannelError {}
    }
    sealed interface MessageError extends MessagingError {
        record MessageNotFound(MessageId id) implements MessageError {}
        record AlreadyDeleted(MessageId id) implements MessageError {}
        record EditWindowClosed(MessageId id) implements MessageError {}
        record ReplyToReply(MessageId id) implements MessageError {}
        record AttachmentNotAllowed(Set<UUID> assetIds) implements MessageError {}
    }
}
```

### Domain services

- `MentionParser` – extracts `<@userId>`, `@here` and `@channel` from text.
- `NotificationAudiencePolicy` – builds `notifyUserIds` from mentions, DM members, thread participants and mute settings.
- `BroadcastMentionPolicy` – who may use `@here` / `@channel` in large channels.
- `ChannelAccessPolicy` – read and post rules from channel visibility, membership, workspace role and archive state.

### Application services (inbound ports)

| Port | Use cases | Service |
| --- | --- | --- |
| `CreateChannelUseCase`, `OpenDmUseCase`, `UpdateChannelUseCase` | Create a channel; find or create a DM; change the name, topic or archived | One per port |
| `AddMembersUseCase`, `ChangeRoleUseCase`, `MuteChannelUseCase`, `RemoveMemberUseCase` | Adding is also how to join, and removing how to leave | One per port |
| `RemoveFromWorkspaceUseCase`, `TellWorkspaceChangedUseCase` | Reactions to events of `auth` | One per port |
| `SendMessageUseCase`, `EditMessageUseCase`, `DeleteMessageUseCase` | Messages and replies | One per port |
| `AddReactionUseCase`, `RemoveReactionUseCase` | Reactions | One per port |
| `MarkReadUseCase` | How far someone has read | `MarkReadHandler` |
| `QueryChat` | Channel lists with unread counts, history pages, thread pages, members | `QueryChatHandler` |
| `TrackPresence` | `heartbeat`, `typing`, `onlineMembers`, `expireStale` | `TrackPresenceHandler` |
| `PurgeMessages` | Backs `MessagingRetention`. A deleted message that still has replies stays as an empty row until they are gone | `PurgeMessagesHandler` |
| `CheckChannelAccess` | Backs `ChannelAccess` and the `CHANNEL` `AssetAccessPolicy` | `CheckChannelAccessHandler` |

Each `...UseCase` changes stored data. It has one method, `handle`, which takes the command of the same name: `SendMessageHandler` handles `SendMessage`. What several handlers need is in `MessageTexts`, `ReactionChanges`, `ChannelAnnouncer`, `ChannelNames` and `ChannelMemberGate`. The command checks that everything is there; the domain checks the rest: channel names, topics, emoji, the length of a message, and the number of people in a DM (`DmKey`, a stable key from the sorted member ids).

Results follow the shared contracts: commands return `Either<MessagingFailure, Void>`, and use cases that return data, such as creating a channel and sending a message, return `Either<MessagingFailure, T>`. `MessagingFailure` is in `port/in`; the application layer maps `MessagingError` to it. `CheckChannelAccess` returns plain values, because its module API does.

- Repeats are a `Right`: a duplicate `clientId` returns the existing message, and marking an older message as read or removing a missing reaction changes nothing.
- `RemoveFromWorkspaceHandler` runs from the `auth.MemberRemoved` event. It returns `Right` when the user is already gone, and the last-owner rule does not stop it, because that user has already left the workspace.

### Outbound ports and adapters

| Port | Kind | Adapter |
| --- | --- | --- |
| `ChannelRecords`, `ChannelMemberRecords`, `MessageRecords`, `ReactionRecords` | Plain records, behind the domain repositories that the application layer implements (`StoredChannelRepository` and so on) | `adapter.out.persistence` (JPA + MapStruct for channels and messages, `JdbcClient` for the others) |
| `ChatQueries` | Query port (unread counts, history, reaction summaries) | `adapter.out.persistence` (`JdbcClient`) |
| `LiveEventBroadcaster` | Publish to a channel, a user, or a workspace’s presence | `adapter.out.redis` |
| `PresenceStore` | Heartbeats, online lists | `adapter.out.redis` |
| `PermissionCache` | Cached access decisions | `adapter.out.redis` |
| `WorkspaceMembership` | Workspace role, user profiles, legal hold | `adapter.out.modules` → `auth.WorkspaceDirectory` |
| `AttachmentValidator` | Check assets can be attached; returns the refused ids | `adapter.out.modules` → `assets.AssetsApi.checkAttachable`, which the service turns into `AttachmentNotAllowed` |
| `IntegrationEventPublisher` | Publish `MessageCreated` etc. | `adapter.out.events` |

### Inbound adapters

- `adapter.in.web` – REST controllers.
- `adapter.in.ws` – STOMP `@MessageMapping` handlers, the `ChannelInterceptor` that authenticates `CONNECT` and authorises `SUBSCRIBE` / `SEND` via `CheckChannelAccess`, and the session registry.
- `adapter.in.redis` – the fan-out subscriber: subscribes to Redis channels for locally connected users and forwards to the local STOMP broker. It only calls `CheckChannelAccess`, for the channels of a user.
- `adapter.in.events` – listeners for `auth.MemberRemoved` and `auth.WorkspaceDeleted`, calling `RemoveFromWorkspaceUseCase` and `TellWorkspaceChangedUseCase`; listener for `auth:access-changed` (Redis) evicting `PermissionCache`.
- `adapter.in.api` – `ChannelAccess` and the `CHANNEL` `AssetAccessPolicy`.
- `adapter.in.scheduling` – presence expiry (ShedLock).

## REST API

Schemas in `contracts/openapi/messaging.yaml`. Writes can go over REST or STOMP; the web app uses STOMP for sending messages and REST for everything else.

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `GET /api/v1/workspaces/{wsId}/channels?joined=true` | Member | Channels the caller is in, with unread count and last message time. `joined=false` lists joinable public channels. |
| `POST /api/v1/workspaces/{wsId}/channels` | Member+ | Create. Body `{ name, topic?, visibility, memberIds? }`. Names are lowercase, 1–80 chars, `[a-z0-9-_]`, unique per workspace. |
| `POST /api/v1/workspaces/{wsId}/dms` | Any role | Body `{ userIds[] }` (1–8 others). Returns the existing DM for the same set of people if one exists. A guest can only start a DM with people who share a channel with them (decided 25 Dec 2026). |
| `GET /api/v1/channels/{id}` | Reader | Channel details and member count. |
| `PATCH /api/v1/channels/{id}` | Channel owner, workspace admin | Rename, change topic, archive or unarchive. |
| `GET /api/v1/channels/{id}/members?cursor=` | Reader | Members. |
| `POST /api/v1/channels/{id}/members` | Channel owner; self (public, not guests) | Body `{ userIds[] }`. Add members, or join with only your own id. Workspace admins can also add people to public channels, and to a private channel that has no owner left. They cannot let themselves into other private channels. |
| `PATCH /api/v1/channels/{id}/members/{userId}` | Channel owner, workspace admin | Body `{ role }`. This is how an owner hands over before leaving. |
| `DELETE /api/v1/channels/{id}/members/{userId}` | Channel owner, workspace admin, self | Remove or leave. |
| `GET /api/v1/channels/{id}/messages?before=&after=&around=&limit=` | Reader | Top-level messages, newest first, with reaction summaries and thread reply counts. Cursor by message id (UUIDv7 sorts by time), with at most one of `before`, `after` and `around`. Returns `{ items, hasOlder, hasNewer }`. `after` returns the messages that directly follow, so repeat it while `hasNewer` is true. A deleted message stays in the list with `deleted: true` and without its text. |
| `GET /api/v1/messages/{id}/replies?cursor=` | Reader | Thread replies, oldest first. |
| `POST /api/v1/channels/{id}/messages` | Poster | Body `{ clientId, text, threadRootId?, assetIds? }`. Same behaviour as the STOMP send. |
| `GET /api/v1/messages/{id}` | Reader | One message or reply. A search result does not say which thread a reply is in; this does. |
| `PATCH /api/v1/messages/{id}` | Author | Edit text. Allowed for 24 hours (Proposed – confirm). |
| `DELETE /api/v1/messages/{id}` | Author, workspace admin | Soft delete; shown as “message deleted” in threads. |
| `PUT /api/v1/messages/{id}/reactions/{emoji}` | Reader | Add own reaction; idempotent. `emoji` is a Unicode emoji or shortcode, max 64 chars. |
| `DELETE /api/v1/messages/{id}/reactions/{emoji}` | Reader | Remove own reaction. |
| `PUT /api/v1/channels/{id}/mute` | Member | Body `{ muted }`. Only for the caller, also in DMs and archived channels. 404 for who can read the channel but is not in it. See “Muting”. |
| `PUT /api/v1/channels/{id}/read` | Reader | Body `{ lastReadMessageId }`. Only moves forward. |

The workspace owner’s right to read every message is for compliance exports. It does not open private channels or DMs here.

“Reader” = `ChannelAccess.canRead`; “Poster” = `canPost` (readers of non-archived channels).

## WebSocket protocol (STOMP)

Endpoint `wss://.../ws/chat`, plain WebSocket (no SockJS). Spring’s simple in-memory broker handles subscriptions on each instance; Redis pub/sub moves events between instances (see key flows).

**Connect:** `CONNECT` with header `Authorization: Bearer <token>`. Heartbeats 10 000 ms both ways. On an expired token, the server sends an `ERROR` frame with `message:TOKEN_EXPIRED` and closes; the client refreshes and reconnects.

**Client sends** (`SEND`):

| Destination | Body | Effect |
| --- | --- | --- |
| `/app/channels/{id}/messages` | `{ clientId, text, threadRootId?, assetIds? }` | Send a message. Acknowledged on `/user/queue/acks`. |
| `/app/channels/{id}/typing` | `{}` | Typing indicator, at most once every 3 s per channel. |
| `/app/presence` | `{ status: "online" \| "away" }` | Heartbeat every 25 s and on status change. |
| /app/auth | { token } | Replace the session’s token after a refresh. The server verifies it (same user) and extends the session; otherwise it closes the session with TOKEN\_EXPIRED 60 s after the old token’s expiry. |

**Client subscribes:**

| Destination | Receives |
| --- | --- |
| `/topic/channels/{id}` | Events for one channel. Subscribe allowed only if `canRead`; the web app subscribes to the open channel and its open thread. |
| `/user/queue/events` | Everything for the caller across channels: `channel.activity`, unread changes, membership changes (also a new DM) and lost access. |
| `/user/queue/acks` | `{ clientId, messageId, createdAt }` or `{ clientId, error }` for each send, where `error` is the same `code` as over REST. |
| `/topic/workspaces/{wsId}/presence` | Presence changes for members of the workspace. |

**Event envelope** (same as the Redis payload): `{ "type", "id", "ts", "data" }`.

| `type` | `data` |
| --- | --- |
| `message.created` | Full message DTO |
| `message.edited` | `{ messageId, channelId, text, editedAt }` |
| `message.deleted` | `{ messageId, channelId }` |
| `reaction.changed` | `{ messageId, emoji, count, userIds (first 20) }` |
| `thread.updated` | `{ rootId, replyCount, lastReplyAt, participantIds (first 5) }` |
| `typing` | `{ channelId, userId }` |
| `channel.updated` | Channel DTO |
| `channel.member-joined`, `channel.member-left` | `{ channelId, userId }` |
| `unread.changed` | `{ channelId, unreadCount, mentionCount }` |
| `channel.mute-changed` | `{ channelId, muted }` on /user/queue/events, for the other tabs and devices of who muted it |
| `presence.changed` | `{ changes: [{ userId, status }] }`: everything that changed in the last second |
| `notification.created` | Notification DTO of the Worker’s API, on `/user/queue/events`. Published by the Worker |
| `resync` | `{}` on /user/queue/events: the instance was cut off from Redis and may have missed events. Fetch again what is open, as after a reconnect |
| `workspace.deleted`, `workspace.restored` | `{ workspaceId }` on /user/queue/events, for every member |
| `access.revoked` | `{ channelId? , workspaceId? }`; the client drops that channel or workspace |
| channel.activity | { channelId, messageId, threadRootId?, authorId, mentionsYou, mentionsEveryone } on /user/queue/events, for every new message in the caller’s channels by someone else. Clients ignore it for the channel they are viewing. It has its own `id` |

Clients de-duplicate by `id` and handle unknown types by ignoring them.

## Data model

Schema `messaging`. Migrations in `db/migration/messaging/`.

```sql
create table channels (
  id             uuid primary key,
  workspace_id   uuid not null,
  kind           text not null check (kind in ('CHANNEL','DM')),
  name           text,                       -- null for DMs
  topic          text,
  visibility     text not null check (visibility in ('PUBLIC','PRIVATE')),  -- DMs are PRIVATE
  dm_key         text,                       -- sorted member ids joined, DMs only
  created_by     uuid not null,
  archived_at    timestamptz,
  last_message_at timestamptz,
  created_at     timestamptz not null default now(),
  updated_at     timestamptz not null,
  version        bigint not null default 0
);
create unique index on channels (workspace_id, name) where kind = 'CHANNEL';
create unique index on channels (workspace_id, dm_key) where kind = 'DM';

create table channel_members (
  channel_id            uuid not null references channels(id),
  user_id               uuid not null,
  workspace_id          uuid not null,
  role                  text not null check (role in ('OWNER','MEMBER')),
  last_read_message_id  uuid,
  muted                 boolean not null default false,
  joined_at             timestamptz not null default now(),
  primary key (channel_id, user_id)
);
create index on channel_members (user_id, workspace_id);

create table messages (
  id              uuid primary key,          -- UUIDv7: time-ordered
  workspace_id    uuid not null,
  channel_id      uuid not null references channels(id),
  thread_root_id  uuid references messages(id),
  author_id       uuid not null,
  client_id       uuid not null,
  text            text not null check (length(text) <= 40000),
  mentions        uuid[] not null default '{}',
  asset_ids       uuid[] not null default '{}',
  mentions_everyone boolean not null default false,  -- @here or @channel by someone who may use it
  reply_count     int not null default 0,     -- root messages only
  last_reply_at   timestamptz,
  edited_at       timestamptz,
  deleted_at      timestamptz,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null,
  version         bigint not null default 0,
  unique (author_id, client_id)
);
create index on messages (channel_id, id desc) where thread_root_id is null;
create index on messages (thread_root_id, id) where thread_root_id is not null;
create index on messages (deleted_at) where deleted_at is not null;

create table reactions (
  message_id  uuid not null references messages(id),
  user_id     uuid not null,
  emoji       text not null,
  created_at  timestamptz not null default now(),
  primary key (message_id, emoji, user_id)
);

create table thread_participants (
  root_id  uuid not null references messages(id),
  user_id  uuid not null,
  joined_at timestamptz not null default now(),
  primary key (root_id, user_id)
);
```

Unread counts are computed, not stored: count of top-level messages with `id > last_read_message_id` in the channel, without the user’s own and deleted ones, capped at 99 in the response. Someone who joins starts with everything read. Mention counts use the `mentions` array with a GIN index, if profiling shows a need.

Edits keep no history in v1 (Proposed – confirm; legal hold may require history).

## Events

| Event | Trigger | `notifyUserIds` |
| --- | --- | --- |
| `MessageCreated` | New message or reply | Mentioned members, all other DM members, thread participants (for replies), minus the author. Who muted the channel only when mentioned by name |
| `MessageEdited` | Text edited | – |
| `MessageDeleted` | Message deleted | – |
| `ChannelChanged` | Create, rename, visibility change, archive | – |

`@here` and `@channel` mentions notify every member and are allowed only for channel owners and workspace admins in channels over 20 members. For others the message is sent, but the words notify nobody.

Messaging listens to:

- `auth.MemberRemoved` → remove the user from all channels in that workspace, publish `access.revoked` to them.
- `auth.WorkspaceDeleted` → send `workspace.deleted` to everyone who was in it, and end their subscriptions. The channels stay as they are; the Worker purges after 30 days.
- `auth.WorkspaceRestored` → send `workspace.restored`. Both look at what the workspace is by then, so a late event does no harm.

## Security

- Every REST call and STOMP frame runs as the user from the JWT. A `ChannelInterceptor` checks `SUBSCRIBE` against `ChannelAccess`, and lets `SEND` through only to the destinations above: anything sent to `/topic` directly would reach other clients. Whether someone may post is checked by the use case and answered in the ack. An `ERROR` frame would end the connection for one message that is no longer allowed.
- When someone loses access, every instance ends their subscriptions that are no longer allowed and sends `access.revoked`.
- Unknown channel or no read access returns 404 (REST) or an `ERROR` frame with `NOT_FOUND` (STOMP `SUBSCRIBE`), so private channel ids are not confirmed.
- Mentions are written in text as `<@userId>`. The server extracts them, keeps only ids of channel members, and stores them in `mentions`. Text is stored as sent; the client escapes it when rendering.
- Rate limits: 5 message sends per second per user, 1 typing event per 3 s per channel, 30 reactions per minute.
- Legal hold: deletes stay soft and are never purged while `WorkspaceDirectory.isUnderLegalHold` is true.

## Key flows

### Sending a message

1. The client sends to `/app/channels/{id}/messages` with a new `clientId` and shows the message as pending.
2. Messaging checks `canPost`, the rate limit, text length, and that each `assetId` belongs to the workspace and is scanned clean (`AssetsApi`).
3. In one transaction it inserts the message (a duplicate `(author_id, client_id)` returns the existing row), updates `channels.last_message_at`, updates the thread root and `thread_participants` for replies, and publishes `MessageCreated`.
4. After commit it publishes `message.created` (and `thread.updated` for replies) on Redis `chat:channel:{id}` and sends the ack to the sender’s `/user/queue/acks`.
5. Spring Modulith sends `MessageCreated` to Kafka; the Worker indexes it and sends notifications.

### Fan-out across app instances

Each app instance keeps an in-memory map of its connected users and the channels they belong to.

1. When a user connects, the instance loads their channel ids and subscribes to `chat:channel:{id}` for each channel not already subscribed, plus `chat:user:{userId}`. It unsubscribes when the last local user of a channel disconnects. Membership changes update the map.
2. On a Redis message for a channel, the instance forwards it to local subscribers of `/topic/channels/{id}` (full event) and sends a `channel.activity` to each local member’s `/user/queue/events` (for unread badges), skipping the author. Messages for a user are sent once per connection, so that every tab and device gets them. Four threads deliver, and each Redis channel always has the same one, so only the events of one channel or user keep their order.
3. The sending instance does not deliver locally first; every delivery goes through Redis, so all instances follow one path. Events are sent to Redis after the commit, in order, by one background thread per instance, so that a slow Redis does not slow down sending. What waited more than 10 s is dropped: clients have fetched it by then.

Redis pub/sub can drop messages during a reconnect. Clients therefore re-fetch `GET /channels/{id}/messages?after=<last id seen>` after any WebSocket or Redis reconnect, and sort and de-duplicate by message id.

### Read state

1. When the user views a channel, the client calls `PUT /channels/{id}/read` with the newest visible message id (debounced to once per 2 s).
2. Messaging moves `last_read_message_id` forward only, then publishes `unread.changed` on `chat:user:{userId}` so the user’s other devices clear the badge.
3. On load, the client takes unread counts from `GET /workspaces/{wsId}/channels` and then keeps them up to date from `channel.activity` and `unread.changed`.

### Muting

Decided 26 Dec 2026. Someone who muted a channel or DM is only notified of messages that mention them by name, not of `@here`, `@channel`, messages in a DM or replies in their threads. `mentionCount` follows the same rule, and the sidebar shows the channel grey with an icon, never bold. `unreadCount` keeps counting, for the line above new messages.

`channel.activity` says apart whether everyone was mentioned (`mentionsEveryone`), because the instance that delivers it does not know who muted the channel; the client does. After `channel.mute-changed` the client fetches the counts again. Leaving a channel ends its mute. There is no end time; one could be added to the body later.

### Presence

1. The client sends `/app/presence` every 25 s and on focus or blur (`online` / `away`).
2. Messaging sets `presence:user:{userId}` (TTL 60 s) and updates `presence:ws:{wsId}` and `presence:workspaces` for each of the user’s workspaces (from the database, not the token, which may not list a new one yet). It publishes `presence.changed` on `presence:events:{wsId}` where that is news: everywhere when the status changed, otherwise only in workspaces where the user was not online yet.
3. A scheduled job every 30 s (one instance at a time, ShedLock) removes users not seen for 60 s from `presence:ws:*` and publishes `offline` for them.
4. Clients also send it when they open another workspace.
5. Each app instance collects the changes of a workspace for one second and sends them to its clients as one event. Otherwise a restart, after which many people come back at once, would cost a message for every pair of colleagues.
6. `GET /api/v1/workspaces/{wsId}/presence` returns the current online list for the initial load.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `CHAT_MAX_TEXT_LENGTH` | `40000` | Maximum message length in characters |
| `CHAT_EDIT_WINDOW` | `PT24H` | How long authors can edit |
| `CHAT_MAX_DM_MEMBERS` | `9` | Including the creator |
| `CHAT_SEND_RATE` | `5` | Messages per second per user |
| `CHAT_REACTION_RATE` | `30` | Reactions per minute per user |
| `CHAT_WS_HEARTBEAT_MS` | `10000` | STOMP heartbeats |
| `CHAT_WS_MAX_SESSIONS_PER_USER` | `10` | Per instance. The oldest session is closed beyond this |
| `CHAT_BROADCAST_MENTION_MIN_MEMBERS` | `20` | Channel size above which only owners and admins may use `@here` / `@channel` |

## Errors and resilience

Expected failures reach `adapter.in.web` and `adapter.in.ws` as a `Left`. Both use the same `code`: REST in problem details, STOMP in the ack.

| Error | Response |
| --- | --- |
| `InvalidRequest` | 400 `INVALID_REQUEST`, listing every invalid field |
| `NotPermitted` | 403 `NOT_PERMITTED` |
| `WorkspaceNotFound`, `ChannelNotFound`, `MemberNotFound`, `MessageNotFound` | 404 `WORKSPACE_NOT_FOUND`, `CHANNEL_NOT_FOUND`, `MEMBER_NOT_FOUND`, `MESSAGE_NOT_FOUND` |
| `NameTaken`, `Archived`, `DmNotEditable`, `LastChannelOwner` | 409 `CHANNEL_NAME_TAKEN`, `CHANNEL_ARCHIVED`, `DM_NOT_EDITABLE`, `LAST_CHANNEL_OWNER` |
| `AlreadyDeleted`, `EditWindowClosed`, `ReplyToReply`, `AttachmentNotAllowed` | 409 `MESSAGE_DELETED`, `EDIT_WINDOW_CLOSED`, `REPLY_TO_REPLY`, `ATTACHMENT_NOT_ALLOWED` |

A PostgreSQL outage stays an exception; `adapter.in.ws` turns it into the ack error `UNAVAILABLE`, the only one the client retries by itself.

| Situation | Behaviour |
| --- | --- |
| Duplicate send (same `clientId`) | Return the existing message in the ack; no second event. |
| PostgreSQL unavailable | Sends fail with an ack error `UNAVAILABLE`; the client keeps the message pending and retries with backoff (1 s, 2 s, 5 s, then every 10 s). |
| Redis unavailable | Messages are saved and acked, but live delivery stops. Readiness stays up; clients recover by re-fetching after reconnect. Presence and typing pause. |
| Kafka unavailable | No effect on chat, and readiness stays up; events wait in the outbox and are sent later. |
| Slow client | Spring’s per-session send buffer limit 512 KB and send time limit 10 s; beyond that the session is closed and the client reconnects and re-fetches. |
| Instance shutdown | Graceful: stop accepting connections, close WebSockets with code 1012 (service restart), 100 per second and all within 12 s, then finish what runs. The gradual end keeps the other instances from getting everyone at once. Clients reconnect to another instance. |

Ingress must allow WebSocket upgrades on `/ws/chat`, with an idle timeout above 30 s. No sticky sessions are needed.

## Observability

- Metrics: `chat_ws_sessions` (gauge), `chat_messages_sent_total`, `chat_send_latency_seconds` (receive to ack), `chat_fanout_latency_seconds` (Redis publish to local delivery, measured from the envelope `ts`), `chat_redis_subscriptions` (gauge), `chat_send_errors_total{code}`.
- Traces: the send flow is one trace from the STOMP frame to the Redis publish; the Kafka event carries `traceparent` so Worker spans join it.
- Logs: never message text. Log `messageId`, `channelId`, `userId`.

## Testing

- **Unit:** mention extraction and filtering, `notifyUserIds` rules (muted, DM, thread, `@here`), DM key building, cursor pagination, permission rules for public, private and archived channels.
- **Rollback:** a reply refused with a `Left` changes neither the message table nor the thread root, and publishes no event.
- **Module:** `@ApplicationModuleTest` with PostgreSQL and Redis Testcontainers; `auth` and `assets` APIs mocked. Assert `MessageCreated` is published with the right fields and only after commit.
- **WebSocket integration:** two app instances in one test (two Spring contexts on random ports) sharing one Redis; a client on each; a message sent on instance A arrives on instance B in under 1 s. Cover reconnect and re-fetch, token expiry, and forbidden subscribe.
- **Idempotency:** the same `clientId` sent twice creates one row and one event.
- **Load (before launch):** `pnpm --filter @collab/load chat`, a Node harness against the running stack: 2,000 connected clients and 50 messages/s across 200 channels; p95 send-to-delivery under 300 ms. See “Load test” below.

### Load test

Each simulated person does what the web app does: connect, subscribe, fetch the first screens, report presence and mark as read. The clients come in within 15 s. Measured on 2026-12-26 on one computer with 8 cores, which also ran the clients and all servers; two instances of the app with 2 GB each. Times are p50 / p95 in ms.

| Situation | Send to delivery | REST |
| --- | --- | --- |
| 10 workspaces, warm | 8 / 19 | 9 / 20 |
| All 2,000 in one workspace, warm | 5 / 14 | 6 / 15 |
| 10 workspaces, both instances just started (4 runs) | 13–16 / 300–2,400 | 13 / 59 |
| An instance is replaced meanwhile, with `DEPLOY=1` (2 runs) | 7–8 / 260–1,500 | 13–17 / 750–1,400 |

- So the target is met, except in the first half minute of instances that just started and during a deploy. The computer was fully busy then, so repeat the test on the cluster before launch.
- Every message arrived once in each case without a deploy, and events reached Kafka within a second. People who lost their connection in the deploy were back after 3–4 s, 95% within 9 s, and fetch what they missed.
- When an instance disappears without a replacement, the other gets everyone at once, and messages take many seconds for up to half a minute. With more instances, each gets a smaller share.
- An instance with 1,000 connections uses up to 1.6 GB, of which about 450 MB outside the heap. With a limit of 1 GB it was killed.

## Build and deploy

- Code: `app/src/main/java/com/<company>/collab/messaging/` `in the hexagonal layout from the shared contracts doc; STOMP handlers and the interceptor in adapter.in.ws, Redis fan-out subscriptions in adapter.in.redis`.
- Runs in the `app` role, with a memory limit of 2 GB for 1,000 connections per pod. Scale the app deployment with an HPA on CPU (70%) and a custom metric of WebSocket sessions per pod (target 1,000).

## Open questions

- [ ] Edit history: does legal hold require keeping earlier versions of edited messages?
- [ ] Are pinned messages, bookmarks or channel sections needed at launch?
