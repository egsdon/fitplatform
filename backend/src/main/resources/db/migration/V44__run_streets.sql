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
