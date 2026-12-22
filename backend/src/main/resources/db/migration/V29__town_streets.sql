-- A town's streets from OpenStreetMap, looked up once for everyone who runs there. Which of them someone ran is worked
-- out from their runs, never stored.
create table town_streets (
    city_id    text        primary key, -- GeoNames' id
    streets    jsonb,                   -- [{name, line}], the line an encoded polyline, precision 5; null until they are here
    fetched_at timestamptz,
    attempts   integer     not null default 0,
    next_try   timestamptz not null
);
