-- Delta sync for the mobile cache: every insert, update and delete of a synced row takes the next value
-- of one global sequence. A client remembers the highest value it has seen and asks for anything newer.
-- Writes for one user are serialized (advisory lock per user), so values become visible in order and a
-- client can't skip a change that commits late.

create sequence sync_seq;

alter table activity add column change_seq bigint;
update activity set change_seq = nextval('sync_seq');
alter table activity alter column change_seq set not null;

create index activity_user_change_idx on activity (user_id, change_seq);
