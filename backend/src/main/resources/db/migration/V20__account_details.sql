-- The owner's phone number, as they typed it; only shown back to them.
alter table user_account add column phone text check (length(phone) between 1 and 32);
-- Their profile picture: its file in the blob store, a new name for each new picture.
alter table user_account add column photo_key text;
