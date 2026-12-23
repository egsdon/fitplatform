-- A day as the phone's health app has it (Apple Health, Health Connect), for those who switched it on. Shown where
-- Garmin has nothing.
create table phone_health_day (
    user_id       uuid          not null references user_account (id) on delete cascade,
    day           date          not null,
    sleep_seconds integer       check (sleep_seconds >= 0),
    deep_seconds  integer       check (deep_seconds >= 0),
    light_seconds integer       check (light_seconds >= 0),
    rem_seconds   integer       check (rem_seconds >= 0),
    awake_seconds integer       check (awake_seconds >= 0),
    hrv           smallint      check (hrv > 0),
    resting_hr    smallint      check (resting_hr > 0),
    steps         integer       check (steps > 0),
    weight_kg     numeric(5, 2) check (weight_kg > 0),
    updated_at    timestamptz   not null,
    primary key (user_id, day)
);

alter table activity drop constraint activity_source_check;
alter table activity add constraint activity_source_check check (source in ('FIT_UPLOAD', 'GARMIN', 'MANUAL', 'HEALTH'));
