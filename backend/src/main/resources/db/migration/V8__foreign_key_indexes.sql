-- Every foreign key gets an index that starts with its columns (SchemaIndexTest checks it stays so). Postgres
-- doesn't make one, and without it deleting a parent row reads the whole child table, every user's rows, to find
-- what to delete or unlink.

-- A draft plan is deleted each time a new draft replaces it, and its workouts with it, soft-deleted ones too,
-- which the old index left out.
drop index scheduled_workout_plan_idx;
create index scheduled_workout_plan_idx on scheduled_workout (plan_id, scheduled_on);

-- When an activity goes, the workout it completed is unlinked; the unique index leaves out soft-deleted workouts.
create index scheduled_workout_activity_idx on scheduled_workout (completed_activity_id)
    where completed_activity_id is not null;

create index workout_match_dismissal_activity_idx on workout_match_dismissal (activity_id);

create index coach_model_call_proposal_idx on coach_model_call (proposal_id) where proposal_id is not null;
