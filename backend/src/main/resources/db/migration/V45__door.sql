-- What is hidden of someone's runs is a circle that lies a way off from their door. Which way comes from this value, which
-- no answer and no export ever holds: whoever knew it could work out where they live.
alter table user_profile add column door uuid not null default gen_random_uuid();
