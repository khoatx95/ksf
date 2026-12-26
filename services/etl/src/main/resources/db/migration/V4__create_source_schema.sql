create table source_schema (
    source_name varchar(63) not null,
    version_no integer not null,
    schema_document jsonb not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_source_schema primary key (source_name, version_no),
    constraint fk_source_schema_source foreign key (source_name) references source (source_name),
    constraint ck_source_schema_version check (version_no > 0)
);

comment on table source_schema is 'Every version of the JSON Schema that the records of a source must meet.';
comment on column source_schema.source_name is 'The source.';
comment on column source_schema.version_no is 'Counts from 1 for each source.';
comment on column source_schema.schema_document is 'The JSON Schema, draft 2020-12.';
comment on column source_schema.created_at is 'When the row was written.';
comment on column source_schema.updated_at is 'When the row last changed.';
comment on column source_schema.created_by is 'Subject of the caller that added the row.';
comment on column source_schema.updated_by is 'Subject of the caller that changed it last.';

grant select, insert on source_schema to etl_app;
