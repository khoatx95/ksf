-- The schemas of the warehouse and who may do what in them (PRD-022 FR-006). The service gives the
-- roles their passwords after each migration, so that none is in a file or a log.
create role etl_sink login;
create role etl_dbt login;
create role etl_reader login;

revoke all on database warehouse from public;
revoke all on schema public from public;
grant connect on database warehouse to etl_sink, etl_dbt, etl_reader;
grant temporary on database warehouse to etl_dbt;

create schema raw;
create schema staging authorization etl_dbt;
create schema intermediate authorization etl_dbt;
create schema marts_next authorization etl_dbt;
create schema marts authorization etl_dbt;

create table raw.event (
    dataset_name varchar(63) not null,
    source_name varchar(63) not null,
    event_id varchar(256) not null,
    event_time timestamptz not null,
    data jsonb not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_event primary key (dataset_name, source_name, event_id, event_time)
);

create index ix_event_created_at on raw.event (created_at);

comment on table raw.event is 'Clean events as Kafka gave them, for 30 days.';
comment on column raw.event.dataset_name is 'The dataset of the event.';
comment on column raw.event.source_name is 'The source that sent it.';
comment on column raw.event.event_id is 'The ID that the sender gave it.';
comment on column raw.event.event_time is 'When it was received; tells repetitions of a sender apart.';
comment on column raw.event.data is 'The event itself, without its envelope.';
comment on column raw.event.created_at is 'When it was loaded.';
comment on column raw.event.updated_at is 'When the row last changed.';

create table raw.lakehouse_table (
    table_name varchar(63) not null,
    table_version bigint not null,
    column_types text not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_lakehouse_table primary key (table_name)
);

comment on table raw.lakehouse_table is 'Which version of each gold table is loaded; its copy is raw.gold_ with the name.';
comment on column raw.lakehouse_table.table_name is 'Name of the gold table in the lake.';
comment on column raw.lakehouse_table.table_version is 'Its version in the lake.';
comment on column raw.lakehouse_table.column_types is 'Its columns with their types.';
comment on column raw.lakehouse_table.created_at is 'When it was loaded first.';
comment on column raw.lakehouse_table.updated_at is 'When this version was loaded.';

-- The sink also watches the size and the queries of the warehouse.
grant usage, create on schema raw to etl_sink;
grant select, insert, delete on raw.event to etl_sink;
grant select, insert, update on raw.lakehouse_table to etl_sink;
grant pg_monitor, pg_signal_backend to etl_sink;

grant usage on schema raw to etl_dbt;
grant select on all tables in schema raw to etl_dbt;
alter default privileges for role etl_sink in schema raw grant select on tables to etl_dbt;

grant usage on schema marts to etl_reader;
alter role etl_reader connection limit 20;
alter role etl_reader set statement_timeout = '60s';
alter role etl_reader set idle_in_transaction_session_timeout = '60s';
alter role etl_reader set default_transaction_read_only = on;
