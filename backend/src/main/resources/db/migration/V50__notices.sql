-- How far someone looked at what others did. The notices themselves are the likes, comments and follows there are.
alter table user_profile add column notices_seen_at timestamptz not null default now();
