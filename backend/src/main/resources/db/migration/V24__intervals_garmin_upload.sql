-- Whether intervals.icu passes planned workouts on to Garmin ("Upload planned workouts" in its settings), as it last
-- said; null until then. Without it, workouts stop at intervals.icu.
alter table intervals_connection add column garmin_upload boolean;
