-- Friends, and the codes that make them. A code works once: it makes two people friends, and lets a new person sign
-- up when it comes from someone the server's owner lists (ALLOWED_EMAILS).
create table invite (
    code       text primary key,
    user_id    uuid        not null references user_account (id) on delete cascade,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    used_by    uuid references user_account (id) on delete set null,
    used_at    timestamptz
);
create index invite_user_idx on invite (user_id);
create index invite_used_by_idx on invite (used_by);

-- Both ways round, one row each.
create table friendship (
    user_id   uuid        not null references user_account (id) on delete cascade,
    friend_id uuid        not null references user_account (id) on delete cascade,
    since     timestamptz not null,
    primary key (user_id, friend_id),
    check (user_id <> friend_id)
);
create index friendship_friend_idx on friendship (friend_id);

-- A first 5K, for someone who doesn't run yet.
alter table training_plan drop constraint training_plan_goal_check;
alter table training_plan add constraint training_plan_goal_check
    check (goal in ('FIRST_FIVE_K', 'FIVE_K', 'TEN_K', 'HALF_MARATHON', 'MARATHON', 'GENERAL_FITNESS'));
