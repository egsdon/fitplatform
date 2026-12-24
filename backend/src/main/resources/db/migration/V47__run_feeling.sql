-- How a completed workout felt, once the runner said so: what the plan's suggestions to go easier or harder are read from.
alter table scheduled_workout add column feeling text check (feeling in ('EASY', 'RIGHT', 'HARD'));
