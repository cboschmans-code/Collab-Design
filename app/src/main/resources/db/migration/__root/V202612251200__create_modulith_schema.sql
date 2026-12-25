create schema if not exists modulith;

-- Spring Modulith 2.2 event publication registry (its v2 schema for PostgreSQL).
create table modulith.event_publication (
  id                      uuid primary key,
  listener_id             text not null,
  event_type              text not null,
  serialized_event        text not null,
  publication_date        timestamptz not null,
  completion_date         timestamptz,
  status                  text,
  completion_attempts     int,
  last_resubmission_date  timestamptz
);
create index on modulith.event_publication using hash (serialized_event);
create index on modulith.event_publication (completion_date);

-- ShedLock: one instance at a time per scheduled job.
create table modulith.shedlock (
  name        text primary key,
  lock_until  timestamptz not null,
  locked_at   timestamptz not null,
  locked_by   text not null
);
