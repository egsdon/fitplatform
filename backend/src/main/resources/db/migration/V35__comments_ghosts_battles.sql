-- A few words under a friend's run.
create table run_comment (
    id          uuid        primary key,
    activity_id uuid        not null references activity (id) on delete cascade,
    user_id     uuid        not null references user_account (id) on delete cascade,
    text        text        not null,
    at          timestamptz not null
);
create index run_comment_activity_idx on run_comment (activity_id, at);
create index run_comment_user_idx on run_comment (user_id);

-- Whether friends can race someone's runs, which shows them the way: off until they turn it on.
alter table user_profile add column share_routes boolean not null default false;

-- Two crews against each other for a week. Without a Monday the other one hasn't said yes. How much of its goal each ran is
-- worked out from the runs, and kept once the week is well over, so that it stays when runners come and go.
create table crew_battle (
    id          uuid        primary key,
    crew_id     uuid        not null references crew (id) on delete cascade, -- the one that asked
    other_id    uuid        not null references crew (id) on delete cascade,
    asked_at    timestamptz not null,
    monday      date,
    share       double precision,
    other_share double precision,
    check (crew_id <> other_id)
);
create index crew_battle_crew_idx on crew_battle (crew_id);
create index crew_battle_other_idx on crew_battle (other_id);
create unique index crew_battle_ask_idx on crew_battle (crew_id, other_id) where monday is null;
