-- Whether someone is in their town's ranking: off until they join. Apart from share_streets, which shows other things.
alter table user_profile add column share_rank boolean not null default false;
