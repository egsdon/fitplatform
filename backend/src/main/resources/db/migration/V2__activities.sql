-- Phase 2: activities imported from FIT files.
-- Measurements are double precision in SI units (m, s, m/s). Cadence: steps/min for foot sports, rpm otherwise.

create table activity (
    id                   uuid primary key,
    user_id              uuid        not null references user_account (id) on delete cascade,
    source               text        not null check (source in ('FIT_UPLOAD', 'GARMIN', 'MANUAL')),
    external_id          text,
    fit_file_key         text,       -- object-storage key of the original file, kept for re-parsing
    fit_sha256           bytea,
    original_file_name   text,
    sport                text        not null,
    sub_sport            text,
    fit_sport            text,       -- raw FIT sport name, for traceability when sport is OTHER
    name                 text        not null,
    start_at             timestamptz not null,
    utc_offset_s         integer,    -- device local time minus UTC; FIT files carry an offset, not a zone name
    elapsed_s            double precision,
    timer_s              double precision,
    moving_s             double precision, -- calculated
    distance_m           double precision,
    avg_speed_mps        double precision,
    max_speed_mps        double precision,
    avg_hr               smallint,
    max_hr               smallint,
    avg_cadence          double precision,
    max_cadence          double precision,
    avg_power            smallint,
    max_power            smallint,
    total_ascent_m       double precision,
    total_descent_m      double precision,
    calories             integer,
    training_load        double precision, -- calculated (see training_load_method)
    training_load_method text,
    training_load_max_hr smallint,         -- the max HR the calculation used
    device_training_load double precision, -- as computed by the device
    start_lat            double precision,
    start_lng            double precision,
    polyline             text,             -- encoded polyline, simplified to ~200 points
    splits_km            jsonb,
    splits_mile          jsonb,
    device_manufacturer  text,
    device_product       text,
    device_software      text,
    version              bigint      not null,
    created_at           timestamptz not null,
    updated_at           timestamptz not null,
    deleted_at           timestamptz       -- tombstone kept for sync; child rows and the file are removed
);
create index activity_user_start_idx on activity (user_id, start_at desc, id desc) where deleted_at is null;
create unique index activity_user_sha_uq on activity (user_id, fit_sha256)
    where deleted_at is null and fit_sha256 is not null;
create unique index activity_user_external_uq on activity (user_id, source, external_id)
    where deleted_at is null and external_id is not null;

create table activity_lap (
    activity_id        uuid        not null references activity (id) on delete cascade,
    lap_index          integer     not null,
    start_at           timestamptz not null,
    elapsed_s          double precision,
    timer_s            double precision,
    distance_m         double precision,
    avg_speed_mps      double precision,
    max_speed_mps      double precision,
    avg_hr             smallint,
    max_hr             smallint,
    avg_cadence        double precision,
    total_ascent_m     double precision,
    total_descent_m    double precision,
    calories           integer,
    trigger            text,
    workout_step_index integer,
    primary key (activity_id, lap_index)
);

-- One row per activity and metric: the samples as gzip-compressed, scaled, delta-encoded varints
-- (see StreamCodec). About 10x smaller than one row per sample, and read as a whole anyway.
create table activity_stream (
    activity_id  uuid             not null references activity (id) on delete cascade,
    metric       text             not null,
    encoding     text             not null,
    scale        double precision not null,
    sample_count integer          not null,
    data         bytea            not null,
    primary key (activity_id, metric)
);

-- Fastest stretch per standard distance in each run. Personal records are queried from here,
-- so deleting or importing activities in any order keeps them correct.
create table activity_best_effort (
    activity_id    uuid             not null references activity (id) on delete cascade,
    effort_type    text             not null,
    user_id        uuid             not null references user_account (id) on delete cascade,
    elapsed_s      double precision not null,
    start_offset_s double precision not null,
    achieved_at    timestamptz      not null,
    primary key (activity_id, effort_type)
);
create index activity_best_effort_rank_idx on activity_best_effort (user_id, effort_type, elapsed_s);
