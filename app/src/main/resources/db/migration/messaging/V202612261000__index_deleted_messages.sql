-- For the daily purge.
create index on messaging.messages (deleted_at) where deleted_at is not null;
