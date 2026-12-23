-- Whether others see the profile picture. Those who set one before this did so when nobody else saw it: they choose it themselves.
alter table user_profile add column photo_shown boolean not null default true;
update user_profile set photo_shown = false where user_id in (select id from user_account where photo_key is not null);

-- What someone won among their friends in a season that is over, kept as it was when they first looked.
create table season_award (
    user_id uuid             not null references user_account (id) on delete cascade,
    season  date             not null, -- its first day
    kind    text             not null,
    value   double precision not null,
    primary key (user_id, season, kind)
);

-- A web page for someone at home: whether the runner is out, and that they finished. One run at a time, none kept.
create table safety_link (
    user_id    uuid primary key references user_account (id) on delete cascade,
    token      text not null unique,
    started_at timestamptz,
    distance_m double precision,
    seconds    int,
    lat        double precision,
    lng        double precision,
    heard_at   timestamptz,
    done_at    timestamptz
);
