-- The tables for readers in the warehouse (PRD-022): when each was published, and what kept the last
-- build from replacing it.
create table mart (
    mart_name varchar(63) not null,
    owner_name varchar(255) not null,
    refreshed_within_seconds bigint not null,
    refreshed_at timestamptz,
    row_count bigint not null,
    failed_tests text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_mart primary key (mart_name),
    constraint ck_mart_refreshed_within_seconds check (refreshed_within_seconds > 0),
    constraint ck_mart_row_count check (row_count >= 0)
);

comment on table mart is 'The marts of the warehouse as readers find them.';
comment on column mart.mart_name is 'Name of the table in the schema marts.';
comment on column mart.owner_name is 'Who answers for it, from the dbt project.';
comment on column mart.refreshed_within_seconds is 'How old the published version may become.';
comment on column mart.refreshed_at is 'When the version that readers see was published; null when none was.';
comment on column mart.row_count is 'Rows of the published version.';
comment on column mart.failed_tests is 'Why the last build did not replace it, one reason per line; empty when it did.';
comment on column mart.created_at is 'When a build named it first.';
comment on column mart.updated_at is 'When the last build ended.';
comment on column mart.created_by is 'Always etl, as no person writes here.';
comment on column mart.updated_by is 'Always etl, as no person writes here.';

grant select, insert, update, delete on mart to etl_app;
