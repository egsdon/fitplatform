-- Who paid for Plus, in which store, and until when.
create table plus (
    user_id    uuid        primary key references user_account (id) on delete cascade,
    store      text        not null,
    product    text        not null,
    proof      text        not null, -- Google's purchase token, or Apple's original transaction id
    until      timestamptz not null,
    checked_at timestamptz not null,
    unique (store, proof)
);

-- A run its runner shows while it goes on: how far and how long, never where. Gone when it ends.
create table live_run (
    user_id    uuid             primary key references user_account (id) on delete cascade,
    started_at timestamptz      not null,
    distance_m double precision not null,
    seconds    integer          not null,
    updated_at timestamptz      not null
);
create table live_cheer (
    n         bigint      generated always as identity primary key,
    runner_id uuid        not null references live_run (user_id) on delete cascade,
    user_id   uuid        not null references user_account (id) on delete cascade,
    cheer     text        not null,
    at        timestamptz not null
);
create index live_cheer_runner_idx on live_cheer (runner_id, n);
create index live_cheer_user_idx on live_cheer (user_id);

-- A crew's relay, one at a time. Who ran their leg, and how fast, is worked out from the runs.
create table crew_relay (
    crew_id    uuid        primary key references crew (id) on delete cascade,
    leg_m      integer     not null,
    started_at timestamptz not null
);
create table crew_relay_leg (
    crew_id  uuid    not null references crew_relay (crew_id) on delete cascade,
    user_id  uuid    not null references user_account (id) on delete cascade,
    position integer not null,
    primary key (crew_id, user_id)
);
create index crew_relay_leg_user_idx on crew_relay_leg (user_id);

-- Two friends, one distance, one day. Without taken_at the friend hasn't said yes.
create table bet (
    id        uuid        primary key,
    user_id   uuid        not null references user_account (id) on delete cascade, -- who asked
    friend_id uuid        not null references user_account (id) on delete cascade,
    meters    integer     not null,
    until     date        not null,
    ends_at   timestamptz not null,
    asked_at  timestamptz not null,
    taken_at  timestamptz,
    check (user_id <> friend_id)
);
create index bet_user_idx on bet (user_id);
create index bet_friend_idx on bet (friend_id);

-- Stretches of road in a town, and each run along them.
create table segment (
    id         uuid        primary key,
    n          bigint      generated always as identity unique,
    city_id    text        not null,
    user_id    uuid        references user_account (id) on delete set null, -- who picked it
    street     text,
    line       text        not null,
    meters     integer     not null,
    created_at timestamptz not null
);
create index segment_city_idx on segment (city_id, n);
create index segment_user_idx on segment (user_id);
create table segment_try (
    segment_id  uuid    not null references segment (id) on delete cascade,
    activity_id uuid    not null references activity (id) on delete cascade,
    user_id     uuid    not null references user_account (id) on delete cascade,
    seconds     integer not null,
    primary key (segment_id, activity_id)
);
create index segment_try_activity_idx on segment_try (activity_id);
create index segment_try_user_idx on segment_try (user_id);

-- A hidden spot a week in each town with a player. The seed places the circle around it, which must not be guessed.
create table treasure (
    city_id text             not null,
    monday  date             not null,
    lat     double precision not null,
    lng     double precision not null,
    seed    bigint           not null,
    primary key (city_id, monday)
);
create table treasure_find (
    city_id     text        not null,
    monday      date        not null,
    user_id     uuid        not null references user_account (id) on delete cascade,
    activity_id uuid        not null references activity (id) on delete cascade,
    at          timestamptz not null,
    primary key (city_id, monday, user_id),
    foreign key (city_id, monday) references treasure (city_id, monday) on delete cascade
);
create index treasure_find_user_idx on treasure_find (user_id);
create index treasure_find_activity_idx on treasure_find (activity_id);

-- The newest segment each run was looked at for, so that every run and segment meet once.
create table town_checked (
    activity_id uuid   primary key references activity (id) on delete cascade,
    up_to       bigint not null
);
