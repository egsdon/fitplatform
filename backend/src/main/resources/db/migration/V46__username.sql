-- A name to sign in with in place of the email, and to be found by. Null until one is chosen.
alter table user_account add column username text check (username ~ '^[a-z0-9_]{3,20}$');
create unique index user_account_username_uq on user_account (username);
