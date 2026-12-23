-- Whether friends hear about the day, never the year.
alter table user_profile add column share_birthday boolean not null default false;

create table birthday_wish (
    user_id uuid        not null references user_account (id) on delete cascade, -- whose birthday it is
    from_id uuid        not null references user_account (id) on delete cascade,
    day     date        not null,
    at      timestamptz not null,
    primary key (user_id, from_id, day)
);
create index birthday_wish_from_idx on birthday_wish (from_id);
