-- Whether followers also see where someone's runs went, without the ends. It counts from when they agreed to the terms that say so.
alter table user_profile add column show_map boolean not null default true;
