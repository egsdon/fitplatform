-- Which version of the terms someone agreed to, and when; 0 is none yet.
alter table user_account add column terms_version integer not null default 0;
alter table user_account add column terms_at timestamptz;

-- ADMIN may use the admin panel. The emails in ADMIN_EMAILS may too, whatever is here.
alter table user_account add column role text not null default 'USER' check (role in ('USER', 'ADMIN'));

-- Plus as a present from an admin.
alter table user_account add column plus_gift_until timestamptz;

-- Two who don't see each other any more.
create table user_block (
    user_id    uuid        not null references user_account (id) on delete cascade, -- who blocked
    blocked_id uuid        not null references user_account (id) on delete cascade,
    at         timestamptz not null,
    primary key (user_id, blocked_id),
    check (user_id <> blocked_id)
);
create index user_block_blocked_idx on user_block (blocked_id);

-- What someone reported, with the words as they were, so that an admin sees them even once they are gone.
create table report (
    id          uuid        primary key,
    reporter_id uuid        references user_account (id) on delete set null,
    reported_id uuid        not null references user_account (id) on delete cascade,
    comment_id  uuid,
    name        text        not null,
    words       text,
    reason      text        not null,
    at          timestamptz not null,
    done_at     timestamptz,
    done_by     uuid        references user_account (id) on delete set null,
    outcome     text
);
create index report_open_idx on report (at) where done_at is null;
create index report_reporter_idx on report (reporter_id);
create index report_reported_idx on report (reported_id);
create index report_done_by_idx on report (done_by);

-- What an admin changed while the server runs; without a row, the server's own settings count.
create table server_switch (
    name  text    primary key,
    is_on boolean not null
);

-- What admins did. Written with it, and never changed.
create table admin_log (
    n        bigint      generated always as identity primary key,
    at       timestamptz not null,
    admin    text        not null, -- the email, which outlives the account
    action   text        not null,
    about    text
);
