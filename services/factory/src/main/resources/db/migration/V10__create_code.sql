-- The code agents submit (PRD-008). factory_app may add and read versions, never change or delete
-- them; uploads that are not complete yet are removed.
alter table submission_request drop constraint ck_submission_request_kind;

alter table submission_request add constraint ck_submission_request_kind
check (submission_kind in ('SPEC', 'DESIGN', 'CODE'));

comment on column submission_sequence.submission_kind is 'SPEC, DESIGN or CODE.';
comment on column submission_request.submission_kind is 'SPEC, DESIGN or CODE.';
comment on column submission_request.version_number is 'The spec, design or code version it stored.';

create table code_version (
    project_id uuid not null,
    version_number integer not null,
    run_id uuid not null,
    base_version integer not null,
    tree_sha256 varchar(64) not null,
    libraries text not null,
    rules text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_version primary key (project_id, version_number),
    constraint fk_code_version_run foreign key (run_id) references pipeline_run (id),
    constraint ck_code_version_number check (version_number > 0)
);

create index ix_code_version_run on code_version (run_id, version_number);

comment on table code_version is 'One immutable version of the code of a run.';
comment on column code_version.project_id is 'The project.';
comment on column code_version.version_number is 'Number of the version within the project, from 1.';
comment on column code_version.run_id is 'The run it was written for.';
comment on column code_version.base_version is 'The version of the run it changes; 0 for the scaffold.';
comment on column code_version.tree_sha256 is 'SHA-256 digest of the whole project and its libraries.';
comment on column code_version.libraries is 'Libraries wanted beyond the starter''s, one per line.';
comment on column code_version.rules is 'Numbered rules that the tests name, one per line.';
comment on column code_version.created_at is 'When the version was submitted.';
comment on column code_version.updated_at is 'Equal to created_at: rows never change.';
comment on column code_version.created_by is 'Subject of the person whose agent submitted it.';
comment on column code_version.updated_by is 'Equal to created_by: rows never change.';

create table code_file (
    project_id uuid not null,
    version_number integer not null,
    file_path varchar(300) not null,
    run_id uuid not null,
    file_text text,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_file primary key (project_id, version_number, file_path),
    constraint fk_code_file_version foreign key (project_id, version_number)
    references code_version (project_id, version_number)
);

create index ix_code_file_run on code_file (run_id, file_path, version_number);

comment on table code_file is 'What a code version did to one file.';
comment on column code_file.project_id is 'The project.';
comment on column code_file.version_number is 'The code version.';
comment on column code_file.file_path is 'Path from the root of the project.';
comment on column code_file.run_id is 'The run of the version.';
comment on column code_file.file_text is 'The new content; null when the version deleted the file.';
comment on column code_file.created_at is 'When the version was submitted.';
comment on column code_file.updated_at is 'Equal to created_at: rows never change.';
comment on column code_file.created_by is 'Subject of the person whose agent submitted it.';
comment on column code_file.updated_by is 'Equal to created_by: rows never change.';

create table code_upload (
    run_id uuid not null,
    project_id uuid not null,
    request_id uuid not null,
    claim_id uuid not null,
    holder_subject varchar(255) not null,
    payload_sha256 varchar(64) not null,
    part_count integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_upload primary key (run_id),
    constraint fk_code_upload_run foreign key (run_id) references pipeline_run (id)
);

create index ix_code_upload_created on code_upload (created_at);

comment on table code_upload is 'A change that arrives in parts; a run has at most one.';
comment on column code_upload.run_id is 'The run.';
comment on column code_upload.project_id is 'The project of the run.';
comment on column code_upload.request_id is 'Request ID of the submission the parts make up.';
comment on column code_upload.claim_id is 'Claim under which it is uploaded.';
comment on column code_upload.holder_subject is 'Subject of the person whose agent uploads it.';
comment on column code_upload.payload_sha256 is 'SHA-256 digest of what the request asks to store.';
comment on column code_upload.part_count is 'How many parts the change has.';
comment on column code_upload.created_at is 'When the first part arrived.';
comment on column code_upload.updated_at is 'When the latest part arrived.';
comment on column code_upload.created_by is 'Subject of the person whose agent uploads it.';
comment on column code_upload.updated_by is 'Subject of the person whose agent uploads it.';

create table code_upload_part (
    run_id uuid not null,
    part_number integer not null,
    part_text text not null,
    byte_count integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_upload_part primary key (run_id, part_number),
    constraint fk_code_upload_part_upload foreign key (run_id) references code_upload (run_id)
    on delete cascade
);

comment on table code_upload_part is 'One part of an incomplete change.';
comment on column code_upload_part.run_id is 'The run of the upload.';
comment on column code_upload_part.part_number is 'Its place, from 1.';
comment on column code_upload_part.part_text is 'This part of the document.';
comment on column code_upload_part.byte_count is 'Its size in UTF-8.';
comment on column code_upload_part.created_at is 'When the part arrived.';
comment on column code_upload_part.updated_at is 'Equal to created_at: parts never change.';
comment on column code_upload_part.created_by is 'Subject of the person whose agent sent it.';
comment on column code_upload_part.updated_by is 'Equal to created_by: parts never change.';

create table run_late_claim (
    run_id uuid not null,
    claim_id uuid not null,
    holder_subject varchar(255) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_late_claim primary key (run_id),
    constraint fk_run_late_claim_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_late_claim is 'The claim of a run that may still deliver after it expired.';
comment on column run_late_claim.run_id is 'The run.';
comment on column run_late_claim.claim_id is 'The latest claim granted on the run.';
comment on column run_late_claim.holder_subject is 'Subject of its holder.';
comment on column run_late_claim.created_at is 'When a claim of the run was first recorded.';
comment on column run_late_claim.updated_at is 'When the latest claim was granted.';
comment on column run_late_claim.created_by is 'Subject of the first holder.';
comment on column run_late_claim.updated_by is 'Subject of the latest holder.';

grant select, insert on code_version to factory_app;
grant select, insert on code_file to factory_app;
grant select, insert, delete on code_upload to factory_app;
grant update (updated_at, updated_by) on code_upload to factory_app;
grant select, insert, delete on code_upload_part to factory_app;
grant select, insert, update, delete on run_late_claim to factory_app;
