-- Who may follow someone: anyone at once, anyone they say yes to, or nobody new. Until now it went by who sees the runs.
alter table user_profile add column follow_rule text not null default 'ASK' check (follow_rule in ('ANYONE', 'ASK', 'NOBODY'));
update user_profile set follow_rule = 'ANYONE' where runs_for = 'EVERYONE';

-- Whether the followed one had a hand in it: false for someone who followed by themselves, which is news to them.
alter table follow add column known boolean not null default true;
