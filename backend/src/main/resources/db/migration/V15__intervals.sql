-- intervals.icu, the free way to put planned workouts on a Garmin watch without a cable. Each person's personal API
-- key, encrypted like other services' tokens (V9) and never sent to the apps, and what was sent to their calendar there.
create table intervals_connection (
    user_id          uuid        primary key references user_account (id) on delete cascade,
    api_key_enc      bytea       not null,
    athlete_id       text        not null,
    athlete_name     text,
    -- KEY_REFUSED: intervals.icu stopped accepting the key, so nothing is sent until a new one is given.
    status           text        not null check (status in ('CONNECTED', 'KEY_REFUSED')),
    connected_at     timestamptz not null,
    -- The highest change_seq of the person's workouts that the last check saw: a higher one means something changed.
    synced_seq       bigint,
    checked_at       timestamptz,
    last_sent_at     timestamptz,
    -- Coming workouts that a watch file can't hold, so they weren't sent.
    not_sendable     int         not null default 0,
    failures         int         not null default 0,
    next_attempt_at  timestamptz,
    last_error       text,
    last_error_at    timestamptz,
    updated_at       timestamptz not null
);

-- A workout on the person's intervals.icu calendar, as it was sent: its id there is our workout's id (external_id).
create table intervals_sent_workout (
    user_id       uuid        not null references intervals_connection (user_id) on delete cascade,
    workout_id    uuid        not null,
    scheduled_on  date        not null,
    -- Of what went into the file: the same hash means there's nothing new to send.
    content_hash  text        not null,
    -- intervals.icu's own id for the event, when its answer gave one.
    event_id      bigint,
    sent_at       timestamptz not null,
    primary key (user_id, workout_id)
);
