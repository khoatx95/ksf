-- Who reads the marts besides the data API (PRD-026 FR-002, FR-004): the dashboards, and analysts with a
-- workspace of their own. Both see what dbt grants to etl_open_reader: marts without restricted columns.
create role etl_open_reader;
grant connect on database warehouse to etl_open_reader;
grant usage on schema marts to etl_open_reader;

create role etl_dashboards login in role etl_open_reader;
alter role etl_dashboards connection limit 10;
alter role etl_dashboards set statement_timeout = '60s';
alter role etl_dashboards set idle_in_transaction_session_timeout = '60s';
alter role etl_dashboards set default_transaction_read_only = on;

-- The server asks the directory for the passwords of its members (deploy/local/compose.yaml).
create role etl_analyst in role etl_open_reader;

-- Large objects belong to no schema, so no limit would count them.
revoke execute on function lo_creat(integer), lo_create(oid), lo_from_bytea(oid, bytea) from public;

create table raw.workspace_table (
    table_id bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_workspace_table primary key (table_id)
);

comment on table raw.workspace_table is 'Since when each table of a workspace is there; PostgreSQL does not know.';
comment on column raw.workspace_table.table_id is 'The table, by the OID of PostgreSQL.';
comment on column raw.workspace_table.created_at is 'When the service saw it first; it is deleted after the retention.';
comment on column raw.workspace_table.updated_at is 'When the row last changed.';

grant select, insert, delete on raw.workspace_table to etl_sink;

-- A view, function or type that uses a mart would keep dbt from replacing the mart.
create function raw.refuse_workspace_command() returns event_trigger language plpgsql as $$
begin
    if exists (
        select from pg_auth_members as membership
        inner join pg_roles as member on member.oid = membership.member
        where membership.roleid = 'etl_analyst'::regrole and member.rolname = session_user
    ) then
        raise exception 'A workspace holds tables only' using errcode = 'insufficient_privilege',
            hint = 'Use "create table ... as select ..." in place of a view.';
    end if;
end
$$;

create event trigger workspace_commands on ddl_command_end
when tag in (
    'CREATE VIEW', 'CREATE MATERIALIZED VIEW', 'CREATE FUNCTION', 'CREATE PROCEDURE', 'CREATE AGGREGATE',
    'CREATE TYPE', 'CREATE DOMAIN', 'CREATE RULE', 'CREATE POLICY'
)
execute function raw.refuse_workspace_command();

-- Gives each analyst a role and a schema, and locks out those who are not in the list any more; their
-- tables are deleted once they are old. Only the owner of the database can call it.
create function raw.open_workspaces(analysts text[]) returns void language plpgsql as $$
declare
    analyst text;
begin
    foreach analyst in array analysts loop
        if not exists (select from pg_roles where rolname = analyst) then
            execute format('create role %I in role etl_analyst', analyst);
        end if;
        if not exists (
            select from pg_auth_members
            where roleid = 'etl_analyst'::regrole and member = quote_ident(analyst)::regrole
        ) then
            raise exception 'The role % is not one of an analyst', analyst;
        end if;
        execute format('alter role %I login connection limit 3', analyst);
        execute format('alter role %I set statement_timeout = ''60s''', analyst);
        execute format('alter role %I set idle_in_transaction_session_timeout = ''60s''', analyst);
        execute format('alter role %I set temp_file_limit = ''1GB''', analyst);
        execute format('alter role %I set search_path = %I, marts', analyst, 'workspace_' || analyst);
        execute format('grant %I to etl_sink', analyst);
        if not exists (select from pg_namespace where nspname = 'workspace_' || analyst) then
            execute format('create schema %I authorization etl_sink', 'workspace_' || analyst);
            execute format('grant usage, create on schema %I to %I', 'workspace_' || analyst, analyst);
        end if;
    end loop;
    for analyst in
        select pg_get_userbyid(member) from pg_auth_members
        where roleid = 'etl_analyst'::regrole and pg_get_userbyid(member) <> all (analysts)
    loop
        execute format('alter role %I nologin', analyst);
        perform pg_terminate_backend(pid) from pg_stat_activity where usename = analyst;
    end loop;
end
$$;

-- What each workspace takes. A closed one lets nobody write until it is small enough again.
create function raw.measure_workspaces() returns table (
    analyst text, byte_count bigint, is_closed boolean
) language plpgsql as $$
begin
    delete from raw.workspace_table where not exists (select from pg_class where oid = table_id);
    insert into raw.workspace_table (table_id)
    select class.oid from pg_class as class
    inner join pg_namespace as namespace on namespace.oid = class.relnamespace
    where namespace.nspname like 'workspace\_%' and class.relkind in ('r', 'p')
    on conflict do nothing;
    return query
    select
        substr(namespace.nspname, 11),
        coalesce(sum(pg_total_relation_size(class.oid)), 0)::bigint,
        not has_schema_privilege(substr(namespace.nspname, 11), namespace.oid, 'create')
    from pg_namespace as namespace
    left join pg_class as class on class.relnamespace = namespace.oid and class.relkind = 'r'
    where namespace.nspname like 'workspace\_%'
    group by namespace.oid, namespace.nspname
    order by namespace.nspname;
end
$$;

-- The service takes over the tables of a workspace that is too large: the analyst can read and empty them,
-- but not write. It gives them back later.
create function raw.close_workspace(analyst text, is_closed boolean) returns void language plpgsql as $$
declare
    workspace text := 'workspace_' || analyst;
    name text;
begin
    if is_closed then
        execute format('revoke create on schema %I from %I', workspace, analyst);
        perform pg_cancel_backend(pid) from pg_stat_activity where usename = analyst and state <> 'idle';
    else
        execute format('grant create on schema %I to %I', workspace, analyst);
    end if;
    for name in
        select class.relname from pg_class as class
        where class.relnamespace = quote_ident(workspace)::regnamespace and class.relkind in ('r', 'p')
    loop
        execute format(
            'alter table %I.%I owner to %I', workspace, name, case when is_closed then 'etl_sink' else analyst end
        );
        if is_closed then
            execute format('grant select, delete, truncate on %I.%I to %I', workspace, name, analyst);
        end if;
    end loop;
end
$$;

-- Counts the tables that are older than the time, and deletes them if asked to.
create function raw.expire_workspaces(before timestamptz, is_deleting boolean) returns bigint
language plpgsql as $$
declare
    old regclass;
    found_count bigint := 0;
begin
    for old in
        select class.oid::regclass from raw.workspace_table as known
        inner join pg_class as class on class.oid = known.table_id
        where known.created_at < before
    loop
        found_count := found_count + 1;
        if is_deleting then
            execute format('drop table if exists %s cascade', old);
        end if;
    end loop;
    return found_count;
end
$$;

-- Counts the rows with the identifier as a value of a column, and deletes them if asked to.
create function raw.erase_from_workspaces(identifier text, is_deleting boolean) returns bigint
language plpgsql as $$
declare
    present regclass;
    is_secured boolean;
    pattern text := '(^|[^[:alnum:]_])'
        || regexp_replace(identifier, '([^[:alnum:]_])', '\\\1', 'g') || '($|[^[:alnum:]_])';
    row_count bigint;
    found_count bigint := 0;
begin
    for present, is_secured in
        select class.oid::regclass, class.relrowsecurity from pg_class as class
        inner join pg_namespace as namespace on namespace.oid = class.relnamespace
        where namespace.nspname like 'workspace\_%' and class.relkind = 'r'
    loop
        -- An owner can hide the rows of a table, also from the service.
        execute format('grant select, delete on %s to etl_sink', present);
        if is_secured then
            execute format('alter table %s disable row level security', present);
        end if;
        if is_deleting then
            execute format('delete from %s as t where t::text ~ $1', present) using pattern;
            get diagnostics row_count = row_count;
        else
            execute format('select count(*) from %s as t where t::text ~ $1', present) into row_count using pattern;
        end if;
        found_count := found_count + row_count;
    end loop;
    return found_count;
end
$$;

revoke execute on all functions in schema raw from public;
grant execute on function raw.measure_workspaces() to etl_sink;
grant execute on function raw.close_workspace(text, boolean) to etl_sink;
grant execute on function raw.expire_workspaces(timestamptz, boolean) to etl_sink;
grant execute on function raw.erase_from_workspaces(text, boolean) to etl_sink;
