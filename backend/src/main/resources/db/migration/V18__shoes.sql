-- Running shoes and the runs done in them, to know when a pair is worn out. Set by the user: Garmin's API has no gear.
create table shoe (
    id               uuid             primary key,
    user_id          uuid             not null references user_account (id) on delete cascade,
    name             text             not null check (char_length(name) between 1 and 60),
    -- What the shoe had run before it was added, as the user set it.
    start_distance_m double precision not null default 0 check (start_distance_m between 0 and 10000000),
    -- New runs get the default shoe: one at most, and never a retired one.
    is_default       boolean          not null default false,
    retired_at       timestamptz,
    added_on         date             not null,
    -- The start of the day it was added, in the user's time zone: runs from then on get it while it is the default.
    in_use_from      timestamptz      not null,
    created_at       timestamptz      not null,
    check (not (is_default and retired_at is not null))
);
create index shoe_user on shoe (user_id);
create unique index shoe_one_default on shoe (user_id) where is_default;

alter table activity add column shoe_id uuid references shoe (id) on delete set null;
create index activity_shoe on activity (shoe_id) where shoe_id is not null;
