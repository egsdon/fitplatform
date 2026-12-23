-- One-time codes sent by email: to confirm the address of a new account, and to set a new password. One row for an
-- address and purpose; a new code replaces the old. By address, as a new account has no user yet.
create table email_code (
    email      text        not null,
    purpose    text        not null check (purpose in ('SIGN_UP', 'PASSWORD')),
    code_hash  text        not null,
    expires_at timestamptz not null,
    tries      int         not null default 0,
    sent_at    timestamptz not null,
    -- How many were sent since when: at most a few a day to one address.
    day_start  timestamptz not null,
    day_sent   int         not null default 1,
    primary key (email, purpose)
);
create index email_code_sent_idx on email_code (sent_at);
