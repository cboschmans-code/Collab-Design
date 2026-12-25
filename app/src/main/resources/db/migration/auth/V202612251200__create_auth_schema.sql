create extension if not exists citext schema public;

create schema if not exists auth;

create table auth.users (
  id              uuid primary key,
  idp_issuer      text not null,
  idp_subject     text not null,
  email           citext not null unique,
  display_name    text not null,
  avatar_asset_id uuid,
  timezone        text not null default 'Europe/Brussels',
  status          text not null default 'ACTIVE' check (status in ('ACTIVE','DISABLED')),
  last_login_at   timestamptz,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null,
  version         bigint not null default 0,
  unique (idp_issuer, idp_subject)
);

create table auth.workspaces (
  id                 uuid primary key,
  name               text not null check (length(name) between 1 and 80),
  slug               text not null unique check (slug ~ '^[a-z0-9-]{3,40}$'),
  created_by         uuid not null,
  legal_hold         boolean not null default false,
  legal_hold_reason  text,
  legal_hold_set_by  uuid,
  legal_hold_set_at  timestamptz,
  deleted_at         timestamptz,
  created_at         timestamptz not null default now(),
  updated_at         timestamptz not null,
  version            bigint not null default 0
);

create table auth.workspace_members (
  workspace_id uuid not null references auth.workspaces(id),
  user_id      uuid not null references auth.users(id),
  role         text not null check (role in ('OWNER','ADMIN','MEMBER','GUEST')),
  invited_by   uuid,
  joined_at    timestamptz not null default now(),
  primary key (workspace_id, user_id)
);
create index on auth.workspace_members (user_id);

create table auth.invitations (
  id           uuid primary key,
  workspace_id uuid not null references auth.workspaces(id),
  email        citext not null,
  role         text not null,
  invited_by   uuid not null,
  expires_at   timestamptz not null,          -- 30 days
  accepted_at  timestamptz,
  revoked_at   timestamptz,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null
);
create unique index on auth.invitations (workspace_id, email)
  where accepted_at is null and revoked_at is null;

create table auth.audit_log (
  id           uuid primary key,
  workspace_id uuid not null,
  actor_id     uuid,
  action       text not null,   -- MEMBER_ADDED, MEMBER_REMOVED, ROLE_CHANGED, LEGAL_HOLD_SET, ...
  target_id    uuid,
  details      jsonb not null default '{}',
  created_at   timestamptz not null default now()
);
create index on auth.audit_log (workspace_id, created_at desc);
