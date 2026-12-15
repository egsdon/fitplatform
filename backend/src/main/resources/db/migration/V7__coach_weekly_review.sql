-- The Monday-morning review: one a week per person. The row is the claim, so two servers never both review someone.
create table coach_weekly_review (
    user_id    uuid        not null references user_account (id) on delete cascade,
    week_of    date        not null, -- the Monday, in the person's own time zone
    claimed_at timestamptz not null,
    outcome    text,                 -- REVIEWED, ASKED (they had already asked that day), or the error code; null while running
    primary key (user_id, week_of)
);
