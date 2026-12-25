create extension if not exists unaccent schema public;
create extension if not exists pg_trgm schema public;

create schema if not exists worker;

-- unaccent() is only STABLE, and a generated column needs an IMMUTABLE function.
create function worker.f_unaccent(text) returns text
  language sql immutable strict parallel safe
  return public.unaccent('public.unaccent'::regdictionary, $1);

create table worker.search_entries (
  id            uuid primary key,              -- same id as the source entity
  workspace_id  uuid not null,
  kind          text not null check (kind in ('MESSAGE','DOCUMENT','FILE')),
  container_id  uuid not null,                 -- channelId, documentId, or the asset's ownerId
  container_kind text not null check (container_kind in ('CHANNEL','DOCUMENT')),
  author_id     uuid,
  title         text,                          -- document title or file name
  body          text,                          -- message text or document plain text
  source_version bigint not null,              -- event time (ms) or snapshotVersion; older updates are ignored
  created_at    timestamptz not null,
  updated_at    timestamptz not null,
  tsv           tsvector generated always as (
                  setweight(to_tsvector('simple', worker.f_unaccent(coalesce(title,''))), 'A') ||
                  setweight(to_tsvector('simple', worker.f_unaccent(coalesce(body,''))), 'B')) stored
);
create index on worker.search_entries using gin (tsv);
create index on worker.search_entries using gin (title gin_trgm_ops);
create index on worker.search_entries (workspace_id, kind, created_at desc);

create table worker.notifications (
  id            uuid primary key,
  workspace_id  uuid not null,
  user_id       uuid not null,
  kind          text not null check (kind in ('MENTION','DM','THREAD_REPLY','DOC_SHARED')),
  title         text not null,               -- "Ada in #design"
  body          text not null,               -- first 200 chars, mentions resolved
  link          text not null,               -- app path, e.g. /w/{slug}/c/{channelId}/m/{messageId}
  source_event_id uuid not null,
  read_at       timestamptz,
  created_at    timestamptz not null default now(),
  unique (user_id, source_event_id, kind)
);
create index on worker.notifications (user_id, created_at desc);

create table worker.push_subscriptions (
  id          uuid primary key,
  user_id     uuid not null,
  endpoint    text not null unique,
  p256dh      text not null,
  auth        text not null,
  user_agent  text,
  created_at  timestamptz not null default now(),
  last_success_at timestamptz
);

create table worker.notification_settings (
  user_id       uuid primary key,
  push_enabled  boolean not null default true,
  quiet_from    time,                          -- in the user's timezone
  quiet_to      time,
  updated_at    timestamptz not null
);

create table worker.processed_events (
  consumer_group text not null,
  event_id       uuid not null,
  processed_at   timestamptz not null default now(),
  primary key (consumer_group, event_id)
);
