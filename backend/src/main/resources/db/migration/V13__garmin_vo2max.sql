-- Garmin's own VO2max for running (its "generic" one), on the days Garmin has one for. The app's estimate from race
-- and best times is never stored: it is worked out when asked for.
create table garmin_vo2max (
    user_id    uuid          not null references user_account (id) on delete cascade,
    day        date          not null,
    -- ml/kg/min: Garmin's whole number, and the same with decimals (null when Garmin sent only the whole one).
    value      integer       not null check (value > 0),
    precise    numeric(5, 2) check (precise > 0),
    updated_at timestamptz   not null,
    primary key (user_id, day)
);

-- The earliest day Garmin has been asked about its VO2max; null before the first time.
alter table garmin_history add column vo2max_from date;
