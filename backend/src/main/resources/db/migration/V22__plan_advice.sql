-- The plan's suggestions are worked out when asked for; only the answers are kept, so that a "no" isn't asked again.
create table plan_advice_answer (
    user_id      uuid        not null references user_account (id) on delete cascade,
    -- What it was about: a day, a workout or a plan's paces.
    subject      text        not null,
    -- In the user's time zone.
    answered_on  date        not null,
    primary key (user_id, subject)
);

-- Days without running. changes holds the workouts it skipped or eased as they were, for ending it early.
create table plan_break (
    id          uuid        primary key,
    user_id     uuid        not null references user_account (id) on delete cascade,
    plan_id     uuid        not null references training_plan (id) on delete cascade,
    reason      text        not null check (reason in ('SICK', 'AWAY')),
    from_day    date        not null,
    to_day      date        not null check (to_day >= from_day),
    easy_until  date,
    changes     jsonb       not null,
    created_at  timestamptz not null,
    ended_at    timestamptz
);
create index plan_break_user on plan_break (user_id);
create index plan_break_plan on plan_break (plan_id);
