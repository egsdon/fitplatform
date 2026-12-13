-- Matching activities to planned workouts (docs/04 §4.5). The link itself is scheduled_workout.completed_activity_id
-- and the step-by-step comparison is scheduled_workout.compliance, both from V4.

alter table scheduled_workout
    add column matched_by text check (matched_by in ('AUTOMATIC', 'MANUAL')),
    add column matched_at timestamptz;

-- An activity completes one workout at most.
create unique index scheduled_workout_activity_uq on scheduled_workout (completed_activity_id)
    where completed_activity_id is not null and deleted_at is null;

-- "Not this one": an activity you unmatched from a workout or declined for it is not suggested for it again.
create table workout_match_dismissal (
    scheduled_workout_id uuid not null references scheduled_workout (id) on delete cascade,
    activity_id uuid not null references activity (id) on delete cascade,
    created_at timestamptz not null,
    primary key (scheduled_workout_id, activity_id)
);
