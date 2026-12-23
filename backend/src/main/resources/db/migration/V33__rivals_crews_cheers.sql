-- One friend to beat. It ends with the friendship.
create table rival (
    user_id  uuid        primary key references user_account (id) on delete cascade,
    rival_id uuid        not null,
    since    timestamptz not null,
    foreign key (user_id, rival_id) references friendship (user_id, friend_id) on delete cascade
);
create index rival_rival_idx on rival (user_id, rival_id);

-- Whether friends see someone's runs: off until they turn it on. Apart from share_rank and share_streets.
alter table user_profile add column share_runs boolean not null default false;

create table cheer (
    activity_id uuid        not null references activity (id) on delete cascade,
    user_id     uuid        not null references user_account (id) on delete cascade,
    at          timestamptz not null,
    primary key (activity_id, user_id)
);
create index cheer_user_idx on cheer (user_id);

-- A few runners with one goal a week. Someone is in one crew at most.
create table crew (
    id         uuid        primary key,
    name       text        not null,
    created_at timestamptz not null
);
create table crew_member (
    user_id   uuid        primary key references user_account (id) on delete cascade,
    crew_id   uuid        not null references crew (id) on delete cascade,
    joined_at timestamptz not null
);
create index crew_member_crew_idx on crew_member (crew_id);
