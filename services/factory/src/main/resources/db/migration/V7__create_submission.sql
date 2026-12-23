-- Specs and designs that agents submit for runs (PRD-005). factory_app may add and read versions,
-- never change or delete them.
create table submission_sequence (
    project_id uuid not null,
    submission_kind varchar(10) not null,
    last_number integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_submission_sequence primary key (project_id, submission_kind),
    constraint fk_submission_sequence_project foreign key (project_id) references project (id)
);

comment on table submission_sequence is 'The number of the latest spec and design version of each project.';
comment on column submission_sequence.project_id is 'The project.';
comment on column submission_sequence.submission_kind is 'SPEC or DESIGN.';
comment on column submission_sequence.last_number is 'Number of the latest version; the next one is one higher.';
comment on column submission_sequence.created_at is 'When the first version was submitted.';
comment on column submission_sequence.updated_at is 'When the latest version was submitted.';
comment on column submission_sequence.created_by is 'Subject of the person of the first version.';
comment on column submission_sequence.updated_by is 'Subject of the person of the latest version.';

create table submission_request (
    project_id uuid not null,
    request_id uuid not null,
    submission_kind varchar(10) not null,
    run_id uuid not null,
    claim_id uuid not null,
    payload_sha256 varchar(64) not null,
    version_number integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_submission_request primary key (project_id, request_id),
    constraint fk_submission_request_run foreign key (run_id) references pipeline_run (id),
    constraint ck_submission_request_kind check (submission_kind in ('SPEC', 'DESIGN'))
);

comment on table submission_request is 'What each request ID stored, so a resend stores nothing new.';
comment on column submission_request.project_id is 'The project.';
comment on column submission_request.request_id is 'Chosen by the agent for one submission.';
comment on column submission_request.submission_kind is 'SPEC or DESIGN.';
comment on column submission_request.run_id is 'The run it was submitted for.';
comment on column submission_request.claim_id is 'Claim under which it was submitted.';
comment on column submission_request.payload_sha256 is 'SHA-256 digest of what the request asked to store.';
comment on column submission_request.version_number is 'The spec or design version it stored.';
comment on column submission_request.created_at is 'When the version was stored.';
comment on column submission_request.updated_at is 'Equal to created_at: rows never change.';
comment on column submission_request.created_by is 'Subject of the person whose agent submitted it.';
comment on column submission_request.updated_by is 'Equal to created_by: rows never change.';

create table spec_version (
    project_id uuid not null,
    version_number integer not null,
    run_id uuid not null,
    spec_bytes bytea not null,
    sha256 varchar(64) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_spec_version primary key (project_id, version_number),
    constraint fk_spec_version_run foreign key (run_id) references pipeline_run (id),
    constraint ck_spec_version_number check (version_number > 0)
);

create index ix_spec_version_run on spec_version (run_id, version_number);

comment on table spec_version is 'One immutable version of a requirements spec.';
comment on column spec_version.project_id is 'The project.';
comment on column spec_version.version_number is 'Number of the version within the project, from 1.';
comment on column spec_version.run_id is 'The run it was written for.';
comment on column spec_version.spec_bytes is 'The spec as JSON, in UTF-8.';
comment on column spec_version.sha256 is 'SHA-256 digest of the spec, in hexadecimal.';
comment on column spec_version.created_at is 'When the version was submitted.';
comment on column spec_version.updated_at is 'Equal to created_at: rows never change.';
comment on column spec_version.created_by is 'Subject of the person whose agent submitted it.';
comment on column spec_version.updated_by is 'Equal to created_by: rows never change.';

create table design_version (
    project_id uuid not null,
    version_number integer not null,
    run_id uuid not null,
    spec_version_number integer not null,
    sha256 varchar(64) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_design_version primary key (project_id, version_number),
    constraint fk_design_version_run foreign key (run_id) references pipeline_run (id),
    constraint fk_design_version_spec foreign key (project_id, spec_version_number)
    references spec_version (project_id, version_number),
    constraint ck_design_version_number check (version_number > 0)
);

create index ix_design_version_run on design_version (run_id, version_number);

comment on table design_version is 'One immutable version of a design: an API contract and migrations.';
comment on column design_version.project_id is 'The project.';
comment on column design_version.version_number is 'Number of the version within the project, from 1.';
comment on column design_version.run_id is 'The run it was written for.';
comment on column design_version.spec_version_number is 'The spec version it designs.';
comment on column design_version.sha256 is 'SHA-256 digest of the spec version number and all files.';
comment on column design_version.created_at is 'When the version was submitted.';
comment on column design_version.updated_at is 'Equal to created_at: rows never change.';
comment on column design_version.created_by is 'Subject of the person whose agent submitted it.';
comment on column design_version.updated_by is 'Equal to created_by: rows never change.';

create table design_file (
    project_id uuid not null,
    version_number integer not null,
    file_path varchar(200) not null,
    file_bytes bytea not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_design_file primary key (project_id, version_number, file_path),
    constraint fk_design_file_version foreign key (project_id, version_number)
    references design_version (project_id, version_number)
);

comment on table design_file is 'One file of a design version.';
comment on column design_file.project_id is 'The project.';
comment on column design_file.version_number is 'The design version.';
comment on column design_file.file_path is 'openapi.yaml or db/migration/<name>.';
comment on column design_file.file_bytes is 'The file, in UTF-8, as submitted.';
comment on column design_file.created_at is 'When the version was submitted.';
comment on column design_file.updated_at is 'Equal to created_at: rows never change.';
comment on column design_file.created_by is 'Subject of the person whose agent submitted it.';
comment on column design_file.updated_by is 'Equal to created_by: rows never change.';

grant select, insert, update on submission_sequence to factory_app;
grant select, insert on submission_request to factory_app;
grant select, insert on spec_version to factory_app;
grant select, insert on design_version to factory_app;
grant select, insert on design_file to factory_app;
