-- What a run did in its runner's town, worked out once from its recording: the pieces of street it went along, and
-- where it began and ended (latitude, longitude, one after the other). It counts for the town's streets as they came at
-- [since] and for the rules it was worked out by; otherwise it is worked out again.
create table run_streets (
    activity_id uuid               primary key references activity (id) on delete cascade,
    city_id     text               not null,
    since       timestamptz        not null,
    rules       smallint           not null,
    pieces      integer[]          not null,
    ends        double precision[] not null
);

-- The town most of someone's runs start in, so that only those of one town are looked at together. Without a town it has
-- to be worked out (again); without a row there is no run outside. [changed] is another number with each run more or less.
create table runner_town (
    user_id uuid   primary key references user_account (id) on delete cascade,
    city_id text,
    changed bigint not null
);
create index runner_town_city_idx on runner_town (city_id);

insert into runner_town (user_id, changed)
select user_id, max(change_seq) from activity where deleted_at is null group by user_id;
