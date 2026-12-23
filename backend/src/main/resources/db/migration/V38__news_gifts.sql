-- Whether what runs now is the free start of a subscription.
alter table plus add column trial boolean not null default false;

-- Plus from a friend: once for each person, ever.
create table plus_gift (
    user_id  uuid        primary key references user_account (id) on delete cascade, -- who got it
    giver_id uuid        references user_account (id) on delete set null,
    at       timestamptz not null,
    until    timestamptz not null
);
create index plus_gift_giver_idx on plus_gift (giver_id);

-- What an admin tells everyone on Home. The newest counts, until its end.
create table announcement (
    id    uuid        primary key,
    text  text        not null,
    at    timestamptz not null,
    until timestamptz not null
);
