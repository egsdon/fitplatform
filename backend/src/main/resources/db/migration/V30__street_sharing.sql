-- Whether someone plays for the streets against the others in their town: off until they turn it on.
alter table user_profile add column share_streets boolean not null default false;
