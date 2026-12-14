-- The coach (docs/05, Phase 6): proposals from the weekly review, and each call to its language model.

create table coach_proposal (
    id uuid primary key,
    user_id uuid not null references user_account (id) on delete cascade,
    status text not null check (status in ('PENDING', 'APPLIED', 'DISMISSED', 'STALE', 'NOTE')),
    summary text not null,
    changes jsonb not null,   -- ProposalChangeDto[]: each change with the workout as it was
    citations jsonb not null, -- CitedFactDto[]: the facts it relies on, as they were
    unknowns jsonb not null,  -- MissingFactDto[]
    based_on date not null,
    model text not null,
    prompt_version text not null,
    created_at timestamptz not null,
    decided_at timestamptz,
    stale_reason text
);

create index coach_proposal_user_idx on coach_proposal (user_id, created_at desc);

-- What was sent and what came back, for debugging, cost and rate limits. Keys and tokens are never stored: the
-- request is the instructions and the athlete's training data. Deleted with the account.
create table coach_model_call (
    id uuid primary key,
    user_id uuid not null references user_account (id) on delete cascade,
    purpose text not null,
    prompt_version text not null,
    model text not null,
    attempt int not null,
    request jsonb not null,
    response text,
    outcome text not null check (outcome in ('STARTED', 'ACCEPTED', 'INVALID', 'REJECTED', 'FAILED')),
    problems jsonb,
    input_tokens int,
    output_tokens int,
    cost_micros bigint,
    latency_ms int,
    proposal_id uuid references coach_proposal (id) on delete set null,
    created_at timestamptz not null
);

create index coach_model_call_user_idx on coach_model_call (user_id, created_at desc);
