-- What someone chose to send to intervals.icu: whole plans, or single workouts. Nothing else goes there. Forgotten with
-- the connection, so connecting again starts with nothing sent.
create table intervals_chosen (
    user_id     uuid        not null references intervals_connection (user_id) on delete cascade,
    plan_id     uuid        references training_plan (id) on delete cascade,
    workout_id  uuid        references scheduled_workout (id) on delete cascade,
    chosen_at   timestamptz not null default now(),
    check (num_nonnulls(plan_id, workout_id) = 1),
    unique (user_id, plan_id),
    unique (user_id, workout_id)
);
create index intervals_chosen_plan on intervals_chosen (plan_id);
create index intervals_chosen_workout on intervals_chosen (workout_id);

-- Until now everything went by itself. What is there stays, and is now something that can be taken off.
insert into intervals_chosen (user_id, plan_id)
select distinct s.user_id, w.plan_id
from intervals_sent_workout s join scheduled_workout w on w.id = s.workout_id
where w.plan_id is not null;

insert into intervals_chosen (user_id, workout_id)
select s.user_id, w.id
from intervals_sent_workout s join scheduled_workout w on w.id = s.workout_id
where w.plan_id is null;
