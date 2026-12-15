-- Phones that receive silent pushes, which tell the app to refresh (docs/06-your-part.md, item 8). The token is the
-- address Firebase (Android) or Apple (iOS) gave the app; one token belongs to one account, whoever signed in last.
create table push_device (
    id            uuid        primary key,
    user_id       uuid        not null references user_account (id) on delete cascade,
    platform      text        not null check (platform in ('ANDROID', 'IOS')),
    token         text        not null unique,
    registered_at timestamptz not null,
    last_seen_at  timestamptz not null
);
create index push_device_user_id on push_device (user_id);
