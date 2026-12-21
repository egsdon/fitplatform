-- Steps, the day's step goal and Garmin's average stress level (0 to 100), from the daily summaries already read.
alter table garmin_health_day
    add column steps      integer  check (steps > 0),
    add column step_goal  integer  check (step_goal > 0),
    add column stress_avg smallint check (stress_avg between 0 and 100);

-- The summaries read before had no steps or stress kept: they are read again, a year back.
update garmin_health_sync set summary_from = null;
