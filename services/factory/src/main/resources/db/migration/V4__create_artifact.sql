-- Metadata of the artifacts in object storage (PRD-002 FR-003, FR-006, DEC-017). factory_app may
-- change only the columns of retention: what was stored never changes.
create table artifact (
    id uuid not null,
    project_id uuid not null,
    artifact_kind varchar(20) not null,
    size_bytes bigint not null,
    sha256 varchar(64) not null,
    superseded_at timestamptz,
    named_by_approval boolean not null,
    expires_at timestamptz,
    expired_at timestamptz,
    content_deleted_at timestamptz,
    row_version bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_artifact primary key (id),
    constraint fk_artifact_project foreign key (project_id) references project (id),
    constraint ck_artifact_kind check (artifact_kind in ('BUILD_LOG', 'CODE'))
);

create index ix_artifact_project on artifact (project_id);
create index ix_artifact_due on artifact (expires_at) where content_deleted_at is null;

comment on table artifact is 'One large file of a project; its content is in object storage.';
comment on column artifact.id is 'Identifier of the artifact.';
comment on column artifact.project_id is 'The project.';
comment on column artifact.artifact_kind is 'BUILD_LOG or CODE.';
comment on column artifact.size_bytes is 'Length of the content.';
comment on column artifact.sha256 is 'SHA-256 digest of the content, verified on each read.';
comment on column artifact.superseded_at is 'When later code replaced this one.';
comment on column artifact.named_by_approval is 'Whether an approval names it, which keeps it longer.';
comment on column artifact.expires_at is 'When the content expires; null while it does not.';
comment on column artifact.expired_at is 'When the deletion of the expired content started.';
comment on column artifact.content_deleted_at is 'When the content was gone; the metadata stays.';
comment on column artifact.row_version is 'Incremented by every change; detects concurrent changes.';
comment on column artifact.created_at is 'When the artifact was stored.';
comment on column artifact.updated_at is 'When its retention last changed.';
comment on column artifact.created_by is 'Subject of the person who stored it.';
comment on column artifact.updated_by is 'Who last changed its retention.';

grant select, insert on artifact to factory_app;
grant update (
    superseded_at, named_by_approval, expires_at, expired_at, content_deleted_at,
    row_version, updated_at, updated_by
) on artifact to factory_app;
