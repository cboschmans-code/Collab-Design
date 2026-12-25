-- @here or @channel, by someone who may use it. Counts as a mention of every member.
alter table messaging.messages add column mentions_everyone boolean not null default false;

-- Shows who was in a thread first.
alter table messaging.thread_participants
  add column joined_at timestamptz not null default now();
