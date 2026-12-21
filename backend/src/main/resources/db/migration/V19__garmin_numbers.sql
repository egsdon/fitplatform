-- Garmin's own training effect of an activity, from its activity list: aerobic and anaerobic, 0.0 to 5.0, and the
-- label of its main benefit (TEMPO, AEROBIC_BASE...). Null where Garmin had none, and for activities not from Garmin.
alter table activity
    add column garmin_aerobic_te   numeric(2, 1) check (garmin_aerobic_te between 0 and 5),
    add column garmin_anaerobic_te numeric(2, 1) check (garmin_anaerobic_te between 0 and 5),
    add column garmin_te_label     text          check (length(garmin_te_label) between 1 and 40);

-- A day's moderate and vigorous intensity minutes, and the weekly goal Garmin had that day, from the daily summaries.
alter table garmin_health_day
    add column intensity_moderate smallint check (intensity_moderate >= 0),
    add column intensity_vigorous smallint check (intensity_vigorous >= 0),
    add column intensity_goal     smallint check (intensity_goal > 0);

-- Garmin's fitness age, the latest it had, with the age it compared it to. And the first day of Garmin's week, 1
-- (Monday) to 7 (Sunday), which its weekly intensity minutes count from.
create table garmin_fitness (
    user_id         uuid          primary key references user_account (id) on delete cascade,
    fitness_age     numeric(4, 1) check (fitness_age > 0),
    age             smallint      check (age > 0),
    week_starts_on  smallint      check (week_starts_on between 1 and 7),
    updated_at      timestamptz   not null
);

-- The summaries read before had no intensity minutes kept: they are read again, a year back.
update garmin_health_sync set summary_from = null;

-- The activity list is gone through again from the newest, so activities already here get their training effect.
-- Only those not here yet are downloaded.
update garmin_history set before_day = null, skip = 0, done = false;
