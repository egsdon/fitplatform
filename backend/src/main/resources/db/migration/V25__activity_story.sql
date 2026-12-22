-- What the owner adds to an activity: a note, and photos (their files' names in the blob store, in the order added).
alter table activity add column note text check (length(note) between 1 and 1000);
alter table activity add column photos uuid[] not null default '{}' check (cardinality(photos) <= 6);
