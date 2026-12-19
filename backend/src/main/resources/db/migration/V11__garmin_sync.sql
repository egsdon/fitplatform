-- What came of each of a person's Garmin activities, so none is downloaded twice, and one deleted here stays deleted.
create table garmin_activity (
    user_id    uuid        not null references user_account (id) on delete cascade,
    garmin_id  bigint      not null,
    -- NO_FILE: entered by hand at Garmin, or without a FIT file. UNREADABLE: a file this server can't read.
    -- FAILED: the download or import broke off; tried again, a few times.
    result     text        not null check (result in ('IMPORTED', 'DUPLICATE', 'NO_FILE', 'UNREADABLE', 'FAILED')),
    attempts   integer     not null default 1,
    updated_at timestamptz not null,
    primary key (user_id, garmin_id)
);

-- How far back the older activities have been fetched: newest first, a few at a time.
create table garmin_history (
    user_id      uuid        primary key references user_account (id) on delete cascade,
    -- The next page: activities started on or before this day (null: from the newest), after skipping this many.
    before_day   date,
    skip         integer     not null default 0,
    done         boolean     not null default false,
    updated_at   timestamptz not null
);
