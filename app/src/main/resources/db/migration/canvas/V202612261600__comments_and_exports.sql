-- Who started a thread, also when their first comment has been erased.
alter table canvas.comment_threads add column created_by uuid not null;

create index on canvas.comment_threads (document_id, id);
create index on canvas.comments (thread_id, id);
create index on canvas.comments (deleted_at) where deleted_at is not null;
create index on canvas.exports (created_at);
