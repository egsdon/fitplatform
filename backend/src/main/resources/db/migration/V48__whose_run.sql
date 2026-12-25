-- Looks for the same run in someone else's log when a file comes in.
create index activity_run_start_idx on activity (start_at) where sport = 'RUNNING' and deleted_at is null;
