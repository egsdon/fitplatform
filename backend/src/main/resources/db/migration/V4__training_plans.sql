-- Phase 4: training plans and the calendar.
-- A plan's workouts are rows of scheduled_workout from the start, drafts included: the calendar and the sync feed
-- leave out workouts of DRAFT plans. Workouts added by hand have no plan.

create table training_plan (
    id                  uuid primary key,
    user_id             uuid        not null references user_account (id) on delete cascade,
    status              text        not null check (status in ('DRAFT', 'ACTIVE', 'PAUSED', 'COMPLETED', 'ABANDONED')),
    goal                text        not null check (goal in ('FIVE_K', 'TEN_K', 'HALF_MARATHON', 'MARATHON', 'GENERAL_FITNESS')),
    race_date           date,
    target_time_s       integer,
    goal_pace_s_per_km  integer,
    start_date          date        not null,
    end_date            date        not null,
    inputs              jsonb       not null, -- PlanInputsDto: what it was generated from, and where each value came from
    warnings            jsonb       not null, -- [PlanWarningDto]
    generator           text        not null,
    generator_version   text        not null,
    coach_rationale     text,
    paused_on           date,
    approved_at         timestamptz,
    ended_at            timestamptz,
    version             bigint      not null,
    created_at          timestamptz not null,
    updated_at          timestamptz not null,
    change_seq          bigint      not null default nextval('sync_seq')
);
create index training_plan_user_idx on training_plan (user_id, created_at desc);
-- At most one current plan per user.
create unique index training_plan_one_current_uq on training_plan (user_id) where status in ('ACTIVE', 'PAUSED');

-- A plan's weeks as generated: the phase, and the planned volume at the time (the live totals come from the workouts).
create table training_week (
    plan_id            uuid    not null references training_plan (id) on delete cascade,
    week_index         integer not null,
    starts_on          date    not null, -- a Monday
    phase              text    not null check (phase in ('BASE', 'BUILD', 'PEAK', 'TAPER', 'RECOVERY', 'RACE')),
    planned_duration_s integer not null,
    planned_distance_m integer,
    planned_load       integer,
    primary key (plan_id, week_index)
);

create table scheduled_workout (
    id                    uuid primary key,
    user_id               uuid        not null references user_account (id) on delete cascade,
    plan_id               uuid references training_plan (id) on delete cascade,
    scheduled_on          date        not null, -- the user's local date
    kind                  text        not null check (kind in ('WORKOUT', 'RACE')),
    role                  text check (role in ('EASY', 'LONG', 'THRESHOLD', 'INTERVALS', 'RACE')),
    sport                 text        not null,
    definition            jsonb       not null, -- WorkoutDefinition (schemaVersion inside)
    estimate              jsonb       not null, -- WorkoutEstimate, calculated by the shared estimator
    status                text        not null check (status in ('PLANNED', 'COMPLETED', 'SKIPPED')),
    completed_activity_id uuid references activity (id) on delete set null,
    compliance            jsonb,
    version               bigint      not null,
    created_at            timestamptz not null,
    updated_at            timestamptz not null,
    deleted_at            timestamptz,      -- tombstone kept for sync
    change_seq            bigint      not null default nextval('sync_seq')
);
create index scheduled_workout_user_date_idx on scheduled_workout (user_id, scheduled_on) where deleted_at is null;
create index scheduled_workout_plan_idx on scheduled_workout (plan_id, scheduled_on) where deleted_at is null;
create index scheduled_workout_user_change_idx on scheduled_workout (user_id, change_seq);
