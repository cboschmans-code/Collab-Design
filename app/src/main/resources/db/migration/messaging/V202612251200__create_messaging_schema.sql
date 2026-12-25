create schema if not exists messaging;

create table messaging.channels (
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
create unique index on messaging.channels (workspace_id, name) where kind = 'CHANNEL';
create unique index on messaging.channels (workspace_id, dm_key) where kind = 'DM';

create table messaging.channel_members (
  channel_id            uuid not null references messaging.channels(id),
  user_id               uuid not null,
  workspace_id          uuid not null,
  role                  text not null check (role in ('OWNER','MEMBER')),
  last_read_message_id  uuid,
  muted                 boolean not null default false,
  joined_at             timestamptz not null default now(),
  primary key (channel_id, user_id)
);
create index on messaging.channel_members (user_id, workspace_id);

create table messaging.messages (
  id              uuid primary key,          -- UUIDv7: time-ordered
  workspace_id    uuid not null,
  channel_id      uuid not null references messaging.channels(id),
  thread_root_id  uuid references messaging.messages(id),
  author_id       uuid not null,
  client_id       uuid not null,
  text            text not null check (length(text) <= 40000),
  mentions        uuid[] not null default '{}',
  asset_ids       uuid[] not null default '{}',
  reply_count     int not null default 0,     -- root messages only
  last_reply_at   timestamptz,
  edited_at       timestamptz,
  deleted_at      timestamptz,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null,
  version         bigint not null default 0,
  unique (author_id, client_id)
);
create index on messaging.messages (channel_id, id desc) where thread_root_id is null;
create index on messaging.messages (thread_root_id, id) where thread_root_id is not null;

create table messaging.reactions (
  message_id  uuid not null references messaging.messages(id),
  user_id     uuid not null,
  emoji       text not null,
  created_at  timestamptz not null default now(),
  primary key (message_id, emoji, user_id)
);

create table messaging.thread_participants (
  root_id  uuid not null references messaging.messages(id),
  user_id  uuid not null,
  primary key (root_id, user_id)
);
