-- Running to a real city: the road there, and the towns along it. How far you are is added up from the runs since
-- starts_at, never stored.
create table journey (
    id         uuid primary key,
    user_id    uuid             not null references user_account (id) on delete cascade,
    from_name  text             not null,
    to_name    text             not null,
    to_lat     double precision not null,
    to_lng     double precision not null,
    starts_at  timestamptz      not null,
    distance_m integer          not null check (distance_m > 0),
    route      text             not null, -- encoded polyline, precision 5
    stops      jsonb            not null, -- [JourneyStopDto], the last one the destination
    created_at timestamptz      not null
);
create index journey_user_idx on journey (user_id, created_at desc);

-- A letter to yourself, read on the plan's race day.
create table plan_letter (
    plan_id    uuid primary key references training_plan (id) on delete cascade,
    text       text        not null check (char_length(text) between 1 and 4000),
    written_at timestamptz not null
);
