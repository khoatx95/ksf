-- The registry of sources (PRD-015). The runtime role etl_app gets only what the service needs.
create table source (
    source_name varchar(63) not null,
    current_version integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_source primary key (source_name),
    constraint ck_source_current_version check (current_version >= 1)
);

comment on table source is 'A source of data and the version of its definition in force.';
comment on column source.source_name is 'Unique name, part of topics and lake paths.';
comment on column source.current_version is 'The version in force; detects concurrent changes.';
comment on column source.created_at is 'When the source was registered.';
comment on column source.updated_at is 'When the source last changed.';
comment on column source.created_by is 'Subject of the caller who registered the source.';
comment on column source.updated_by is 'Subject of the caller who last changed it.';

create table source_version (
    source_name varchar(63) not null,
    version_no integer not null,
    source_type varchar(20) not null,
    endpoint_uri varchar(2000),
    dataset_name varchar(63) not null,
    schedule_cron varchar(100),
    owner_contact varchar(255) not null,
    ordering_key varchar(200),
    data_classification varchar(20) not null,
    credential_path varchar(200),
    source_options jsonb not null,
    is_enabled boolean not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_source_version primary key (source_name, version_no),
    constraint fk_source_version_source foreign key (source_name) references source (source_name),
    constraint ck_source_version_classification check (
        data_classification in ('PUBLIC', 'INTERNAL', 'CONFIDENTIAL', 'RESTRICTED')
    )
);

create index ix_source_version_dataset on source_version (dataset_name);

comment on table source_version is 'One definition of a source; a change adds a row, none is ever changed.';
comment on column source_version.source_name is 'The source.';
comment on column source_version.version_no is 'Counts from 1 for each source.';
comment on column source_version.source_type is 'What kind of system the source is.';
comment on column source_version.endpoint_uri is 'How to reach it, over TLS; null when it calls the service.';
comment on column source_version.dataset_name is 'The dataset that the source feeds.';
comment on column source_version.schedule_cron is 'When its job runs: a cron expression of five fields, in UTC.';
comment on column source_version.owner_contact is 'Who owns the source: an email address or a team.';
comment on column source_version.ordering_key is 'The field whose equal values keep their order.';
comment on column source_version.data_classification is 'PUBLIC, INTERNAL, CONFIDENTIAL or RESTRICTED.';
comment on column source_version.credential_path is 'The Vault path of its credential, never the credential.';
comment on column source_version.source_options is 'Settings of the module that reads the source.';
comment on column source_version.is_enabled is 'Whether the source is read.';
comment on column source_version.created_at is 'When this version was made.';
comment on column source_version.updated_at is 'Equal to created_at: versions never change.';
comment on column source_version.created_by is 'Subject of the caller who made this version.';
comment on column source_version.updated_by is 'Equal to created_by: versions never change.';

grant usage on schema public to etl_app;
grant select, insert, update on source to etl_app;
grant select, insert on source_version to etl_app;
