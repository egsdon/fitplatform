-- The owner's Garmin Personal API key, when they gave it in the app rather than in the server's settings. Encrypted
-- like other services' tokens (V9), and never sent back.
create table garmin_key (
    user_id      uuid        primary key references user_account (id) on delete cascade,
    api_key_enc  bytea       not null,
    saved_at     timestamptz not null
);
