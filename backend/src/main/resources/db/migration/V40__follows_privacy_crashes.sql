-- Who follows whom. Until accepted it is a request. Two accepted ones, one each way, make a friendship.
create table follow (
    user_id     uuid        not null references user_account (id) on delete cascade, -- who follows
    followed_id uuid        not null references user_account (id) on delete cascade,
    accepted    boolean     not null,
    since       timestamptz not null,
    primary key (user_id, followed_id),
    check (user_id <> followed_id)
);
create index follow_followed_idx on follow (followed_id);
insert into follow (user_id, followed_id, accepted, since) select user_id, friend_id, true, since from friendship;

-- Friends saw the runs of those who shared them; now followers do, and the friends are the followers there are.
alter table user_profile add column runs_for text not null default 'FOLLOWERS' check (runs_for in ('EVERYONE', 'FOLLOWERS', 'ME'));
update user_profile set runs_for = 'ME' where not share_runs;
alter table user_profile drop column share_runs;

-- Found by name. Those who signed up before this choose it themselves.
alter table user_profile add column findable boolean not null default true;
update user_profile set findable = false;

-- One activity nobody else sees.
alter table activity add column hidden boolean not null default false;

-- When the app stopped by itself: the kind of error and where in the code, never its words.
create table crash_report (
    id          uuid        primary key,
    user_id     uuid        not null references user_account (id) on delete cascade,
    platform    text        not null,
    app_version text        not null,
    system      text        not null,
    device      text        not null,
    at          timestamptz not null,
    received_at timestamptz not null,
    error       text        not null,
    stack       text        not null
);
create index crash_report_user_idx on crash_report (user_id);
create index crash_report_received_idx on crash_report (received_at);
