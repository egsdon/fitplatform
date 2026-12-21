-- Garmin's own daily health numbers, read with the owner's Personal API key: sleep, HRV, resting heart rate, Body
-- Battery and weight. Each is kept as Garmin sent it, a day at a time; null where Garmin had none. The day is Garmin's
-- calendar date in the user's own time zone: a night belongs to the morning it ends.
create table garmin_health_day (
    user_id              uuid          not null references user_account (id) on delete cascade,
    day                  date          not null,
    sleep_seconds        integer       check (sleep_seconds >= 0),
    deep_seconds         integer       check (deep_seconds >= 0),
    light_seconds        integer       check (light_seconds >= 0),
    rem_seconds          integer       check (rem_seconds >= 0),
    awake_seconds        integer       check (awake_seconds >= 0),
    sleep_score          smallint      check (sleep_score between 0 and 100),
    -- Milliseconds: the night's average, the last 7 days' average, Garmin's status and its "balanced" range.
    hrv_night            smallint      check (hrv_night > 0),
    hrv_week             smallint      check (hrv_week > 0),
    hrv_status           text          check (hrv_status in ('BALANCED', 'UNBALANCED', 'LOW', 'POOR')),
    hrv_balanced_low     smallint      check (hrv_balanced_low > 0),
    hrv_balanced_high    smallint      check (hrv_balanced_high > 0),
    resting_hr           smallint      check (resting_hr > 0),
    -- 5 to 100: the day's highest and lowest, and the latest value Garmin had when asked.
    body_battery_high    smallint      check (body_battery_high between 0 and 100),
    body_battery_low     smallint      check (body_battery_low between 0 and 100),
    body_battery_latest  smallint      check (body_battery_latest between 0 and 100),
    weight_kg            numeric(5, 2) check (weight_kg > 0),
    updated_at           timestamptz   not null,
    primary key (user_id, day)
);

-- How far back each kind has been asked for; null before the first time. Days after it are asked again as they come.
create table garmin_health_sync (
    user_id      uuid        primary key references user_account (id) on delete cascade,
    sleep_from   date,
    hrv_from     date,
    summary_from date,
    weight_from  date,
    -- The day of the last Garmin weight put in the profile: a weight typed in the app stays until a newer one comes.
    weight_applied_on date,
    updated_at   timestamptz not null
);

-- The heart rate zones Garmin uses: for running if set, otherwise its default ones. Floors in beats per minute.
create table garmin_hr_zones (
    user_id     uuid        primary key references user_account (id) on delete cascade,
    sport       text        not null,
    method      text,
    max_hr      smallint    check (max_hr > 0),
    resting_hr  smallint    check (resting_hr > 0),
    threshold_hr smallint   check (threshold_hr > 0),
    zone1_floor smallint    not null check (zone1_floor > 0),
    zone2_floor smallint    not null check (zone2_floor > zone1_floor),
    zone3_floor smallint    not null check (zone3_floor > zone2_floor),
    zone4_floor smallint    not null check (zone4_floor > zone3_floor),
    zone5_floor smallint    not null check (zone5_floor > zone4_floor),
    updated_at  timestamptz not null
);
