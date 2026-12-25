create schema if not exists canvas;

create table canvas.documents (
  id                     uuid primary key,
  workspace_id           uuid not null,
  title                  text not null check (length(title) between 1 and 120),
  owner_id               uuid not null,
  current_snapshot_version bigint not null default 0,
  state_bytes            int not null default 0,
  projection_status      text not null default 'OK' check (projection_status in ('OK','INVALID')),
  last_edited_at         timestamptz,
  thumbnail_key          text,
  deleted_at             timestamptz,
  created_at             timestamptz not null default now(),
  updated_at             timestamptz not null,
  version                bigint not null default 0
);
create index on canvas.documents (workspace_id, last_edited_at desc) where deleted_at is null;

create table canvas.document_grants (
  document_id   uuid not null references canvas.documents(id),
  subject_type  text not null check (subject_type in ('USER','CHANNEL','WORKSPACE')),
  subject_id    uuid not null,                 -- userId, channelId or workspaceId
  role          text not null check (role in ('EDITOR','VIEWER')),
  granted_by    uuid not null,
  granted_at    timestamptz not null default now(),
  primary key (document_id, subject_type, subject_id)
);
create index on canvas.document_grants (subject_type, subject_id);

create table canvas.snapshots (
  document_id     uuid not null references canvas.documents(id),
  version         bigint not null,
  state           bytea not null,
  projection      jsonb,
  schema_version  int not null,
  state_bytes     int not null,
  kind            text not null check (kind in ('AUTO','NAMED')),
  name            text,
  created_by      uuid,                         -- the user who named it; null for AUTO
  editor_ids      uuid[] not null default '{}',
  yjs_version     text not null,
  stream_id       text,                         -- last Redis stream entry covered
  created_at      timestamptz not null default now(),
  primary key (document_id, version),
  unique (document_id, stream_id)
);
alter table canvas.snapshots alter column state set storage external;  -- skip TOAST compression; Yjs state is already compact

create table canvas.comment_threads (
  id            uuid primary key,
  workspace_id  uuid not null,
  document_id   uuid not null references canvas.documents(id),
  page_id       text not null,
  anchor        jsonb not null,                 -- { "nodeId": "..." } or { "x": 120, "y": 80 }
  resolved_at   timestamptz,
  resolved_by   uuid,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null,
  version       bigint not null default 0
);
create table canvas.comments (
  id          uuid primary key,
  thread_id   uuid not null references canvas.comment_threads(id),
  author_id   uuid not null,
  body        text not null check (length(body) between 1 and 5000),
  edited_at   timestamptz,
  deleted_at  timestamptz,
  created_at  timestamptz not null default now()
);

create table canvas.exports (
  id               uuid primary key,
  workspace_id     uuid not null,
  document_id      uuid not null,
  snapshot_version bigint not null,
  format           text not null check (format in ('png','pdf')),
  page_id          text,
  status           text not null check (status in ('REQUESTED','COMPLETED','FAILED')),
  object_key       text,
  error            text,
  requested_by     uuid not null,
  created_at       timestamptz not null default now(),
  updated_at       timestamptz not null
);

create table canvas.workspace_settings (
  workspace_id           uuid primary key,
  collaboration_enabled  boolean not null default false,
  updated_by             uuid,
  updated_at             timestamptz not null
);
