create schema if not exists assets;

create table assets.assets (
  id               uuid primary key,
  workspace_id     uuid not null,
  owner_type       text not null check (owner_type in ('CHANNEL','DOCUMENT','USER')),
  owner_id         uuid not null,
  uploaded_by      uuid not null,
  file_name        text not null check (length(file_name) between 1 and 255),
  content_type     text not null,
  size_bytes       bigint not null check (size_bytes between 1 and 104857600),
  object_key       text not null unique,          -- {workspaceId}/{assetId}/original
  status           text not null,
  scan_status      text,                          -- CLEAN, INFECTED, FAILED
  thumbnail_keys   text[] not null default '{}',
  width            int,
  height           int,
  sha256           text,                          -- set by the Worker
  deleted_at       timestamptz,
  created_at       timestamptz not null default now(),
  updated_at       timestamptz not null,
  version          bigint not null default 0
);
create index on assets.assets (workspace_id, owner_type, owner_id);
create index on assets.assets (status, created_at) where status in ('PENDING_UPLOAD','SCANNING');
