-- A connection to an outside service, Garmin first. Tokens are stored encrypted (AES-256-GCM, a key from the
-- server's environment), never in the clear, and are never sent to the apps or included in an export.
create table external_integration (
    id                       uuid        primary key,
    user_id                  uuid        not null references user_account (id) on delete cascade,
    provider                 text        not null check (provider in ('GARMIN')),
    -- The account's id at the provider. Garmin's comes from its API, read once the API client exists.
    external_user_id         text,
    access_tier              text        not null check (access_tier in ('PERSONAL', 'STARTER', 'ENTERPRISE')),
    access_token_enc         bytea,
    refresh_token_enc        bytea,
    token_expires_at         timestamptz,
    granted_scopes           text[]      not null default '{}',
    status                   text        not null check (status in ('CONNECTED', 'NEEDS_REAUTH', 'DISCONNECTED', 'REVOKED_BY_USER')),
    connected_at             timestamptz,
    disconnected_at          timestamptz,
    last_successful_sync_at  timestamptz,
    last_error_at            timestamptz,
    last_error               text,
    updated_at               timestamptz not null,
    unique (user_id, provider),
    unique (provider, external_user_id)
);

-- A sign-in started with the provider and not finished: PKCE (RFC 7636). Used once; 10 minutes to finish.
create table oauth_pending_auth (
    state              text        primary key,
    user_id            uuid        not null references user_account (id) on delete cascade,
    provider           text        not null check (provider in ('GARMIN')),
    code_verifier_enc  bytea       not null,
    expires_at         timestamptz not null
);
create index oauth_pending_auth_user_id on oauth_pending_auth (user_id);
create index oauth_pending_auth_expires_at on oauth_pending_auth (expires_at);
