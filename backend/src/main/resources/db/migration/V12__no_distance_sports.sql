-- Watches write distance 0 all through sports they don't measure distance in, such as strength training.
-- Those zeros were stored as measurements, so the app showed 0.00 km, no speed and a moving time of 0:00.
-- The file reader now leaves them out; this does the same for activities that are already stored.
create temporary table unmeasured on commit drop as
select id from activity
where source in ('FIT_UPLOAD', 'GARMIN')
  and distance_m = 0
  and coalesce(avg_speed_mps, 0) = 0
  and coalesce(max_speed_mps, 0) = 0;

update activity_lap set distance_m = null, avg_speed_mps = null, max_speed_mps = null
where activity_id in (select id from unmeasured);

delete from activity_stream
where activity_id in (select id from unmeasured) and metric in ('DISTANCE', 'SPEED');

-- A new version and change number, so phones that already have these activities fetch them again.
update activity
set distance_m = null, avg_speed_mps = null, max_speed_mps = null, moving_s = null,
    version = version + 1, updated_at = now(), change_seq = nextval('sync_seq')
where id in (select id from unmeasured);
