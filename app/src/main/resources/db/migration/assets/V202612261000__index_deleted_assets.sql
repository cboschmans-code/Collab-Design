-- For the daily purge.
create index on assets.assets (deleted_at) where deleted_at is not null;
