-- The user the app signs in to the database as. It owns the app's tables and can do nothing else: no other databases or
-- users, no files or programs of the server. deploy.sh runs this as "fitplatform", the database's own administrator, and
-- then sets the password. Safe to run again.
set lock_timeout = '20s';
do $$
declare
    app constant text := 'fitplatform_app';
    thing text;
begin
    if not exists (select from pg_roles where rolname = app) then
        execute format('create role %I', app);
    end if;
    execute format('alter role %I login nosuperuser nocreatedb nocreaterole noreplication nobypassrls', app);
    -- Who owns the database may also make tables in it, as the updates of the app do.
    execute format('alter database %I owner to %I', current_database(), app);
    -- The numbering of a table's column goes along with its table.
    for thing in
        select c.oid::regclass::text from pg_class c
        where c.relnamespace = 'public'::regnamespace and c.relkind in ('r', 'p', 'v', 'm', 'S') and c.relowner <> app::regrole
          and not exists (select from pg_depend d where d.classid = 'pg_class'::regclass and d.objid = c.oid and c.relkind = 'S' and d.deptype in ('a', 'i'))
    loop
        execute format('alter table %s owner to %I', thing, app);
    end loop;
end $$;
