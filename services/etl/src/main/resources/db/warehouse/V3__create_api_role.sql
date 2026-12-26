-- The role of the data API (PRD-024 FR-003): what readers of the marts may see, and the copies of the gold
-- tables. It cannot change anything.
create role etl_api login in role etl_reader;
alter role etl_api connection limit 20;
alter role etl_api set statement_timeout = '5s';
alter role etl_api set idle_in_transaction_session_timeout = '5s';
alter role etl_api set default_transaction_read_only = on;

grant usage on schema raw to etl_api;
grant select on raw.lakehouse_table to etl_api;
-- The sink makes only the copies of the gold tables; raw.event belongs to the owner.
alter default privileges for role etl_sink in schema raw grant select on tables to etl_api;

do $$
declare
    copy text;
begin
    for copy in select tablename from pg_tables where schemaname = 'raw' and tablename like 'gold\_%' loop
        execute format('grant select on raw.%I to etl_api', copy);
    end loop;
end
$$;
