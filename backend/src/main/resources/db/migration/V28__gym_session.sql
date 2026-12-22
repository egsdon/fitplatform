-- What was lifted in a strength activity, as the user wrote it down: exercises with their sets. Always read and saved whole.
create table gym_session (
    activity_id uuid        primary key references activity (id) on delete cascade,
    user_id     uuid        not null references user_account (id) on delete cascade,
    exercises   jsonb       not null,
    updated_at  timestamptz not null
);
create index gym_session_user on gym_session (user_id);
