-- The pace of each run at an easy heart rate (from_bpm up to until_bpm), worked out from its samples once.
create table run_easy_pace (
    activity_id    uuid primary key references activity (id) on delete cascade,
    from_bpm       integer          not null,
    until_bpm      integer          not null,
    seconds_per_km double precision,          -- null: not an easy run
    seconds        double precision not null  -- how long it was at that heart rate
);
