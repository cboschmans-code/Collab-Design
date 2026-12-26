-- Names without accents, so that "cafe" finds "Café.pdf" too.
drop index worker.search_entries_title_idx;
create index search_entries_title_idx
  on worker.search_entries using gin (worker.f_unaccent(title) public.gin_trgm_ops);
-- For the newest matches of a common word.
create index on worker.search_entries (workspace_id, created_at desc);
create index search_entries_container_id_idx on worker.search_entries (container_id);

-- What was deleted, so that an event that arrives late does not bring it back.
create table worker.search_removals (
  id          uuid primary key,                -- of a message, document, file or workspace
  removed_at  timestamptz not null             -- the time of the event
);
create index on worker.search_removals (removed_at);

-- For snippets: highlights "café" when someone searches for "cafe".
create text search configuration worker.simple_unaccent (copy = pg_catalog.simple);
alter text search configuration worker.simple_unaccent
  alter mapping for hword, hword_part, word with public.unaccent, pg_catalog.simple;

-- Unread first and often: the bell asks for the count with every page.
create index notifications_unread_idx on worker.notifications (user_id) where read_at is null;
-- For the retention job.
create index on worker.notifications (created_at);
create index on worker.push_subscriptions (user_id);
