-- Garmin's predicted race times, as the user copied them from the watch: Garmin doesn't send them to other apps. The
-- app's own estimates are never stored.
create table garmin_prediction (
    user_id    uuid          not null references user_account (id) on delete cascade,
    distance_m numeric(7, 1) not null check (distance_m > 0),
    seconds    integer       not null check (seconds > 0),
    -- The day the user set it, in their time zone.
    set_on     date          not null,
    primary key (user_id, distance_m)
);
