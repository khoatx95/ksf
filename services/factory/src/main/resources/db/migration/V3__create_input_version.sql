-- Versions of a project's input (PRD-002 FR-001, FR-002). factory_app may add and read versions,
-- never change or delete them.
create table input_sequence (
    project_id uuid not null,
    last_number integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_input_sequence primary key (project_id),
    constraint fk_input_sequence_project foreign key (project_id) references project (id)
);

comment on table input_sequence is 'The number of the latest input version of each project.';
comment on column input_sequence.project_id is 'The project.';
comment on column input_sequence.last_number is 'Number of the latest version; the next one is one higher.';
comment on column input_sequence.created_at is 'When the first version was submitted.';
comment on column input_sequence.updated_at is 'When the latest version was submitted.';
comment on column input_sequence.created_by is 'Subject of the author of the first version.';
comment on column input_sequence.updated_by is 'Subject of the author of the latest version.';

create table input_version (
    project_id uuid not null,
    version_number integer not null,
    input_bytes bytea not null,
    size_bytes bigint not null,
    sha256 varchar(64) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_input_version primary key (project_id, version_number),
    constraint fk_input_version_project foreign key (project_id) references project (id),
    constraint ck_input_version_number check (version_number > 0)
);

comment on table input_version is 'One immutable version of the input of a project.';
comment on column input_version.project_id is 'The project.';
comment on column input_version.version_number is 'Number of the version within the project, from 1.';
comment on column input_version.input_bytes is 'The input, byte for byte as submitted.';
comment on column input_version.size_bytes is 'Length of the input.';
comment on column input_version.sha256 is 'SHA-256 digest of the input, in hexadecimal.';
comment on column input_version.created_at is 'When the version was submitted.';
comment on column input_version.updated_at is 'Equal to created_at: versions never change.';
comment on column input_version.created_by is 'Subject of the author.';
comment on column input_version.updated_by is 'Equal to created_by: versions never change.';

grant select, insert, update on input_sequence to factory_app;
grant select, insert on input_version to factory_app;
