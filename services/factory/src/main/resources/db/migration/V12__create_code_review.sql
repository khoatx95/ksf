-- The automated review of a code version that built (PRD-010). factory_app adds a review with the
-- result of its build; it never changes or deletes one.
create table code_review (
    build_id uuid not null,
    project_id uuid not null,
    run_id uuid not null,
    version_number integer not null,
    tree_sha256 varchar(64) not null,
    blocking boolean not null,
    findings text not null,
    rules text not null,
    deleted_tests text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_review primary key (build_id),
    constraint fk_code_review_build foreign key (build_id) references code_build (id),
    constraint fk_code_review_run foreign key (run_id) references pipeline_run (id)
);

create index ix_code_review_run on code_review (run_id, version_number);

comment on table code_review is 'The automated review of one code version that built.';
comment on column code_review.build_id is 'The build that the review belongs to.';
comment on column code_review.project_id is 'The project.';
comment on column code_review.run_id is 'The run.';
comment on column code_review.version_number is 'The code version that was reviewed.';
comment on column code_review.tree_sha256 is 'The digest of the reviewed project.';
comment on column code_review.blocking is 'Whether the run went back to the agent.';
comment on column code_review.findings is 'The findings of the scanners, as JSON.';
comment on column code_review.rules is 'The mutation score of each numbered rule, as JSON.';
comment on column code_review.deleted_tests is 'Tests that the version no longer has, as JSON.';
comment on column code_review.created_at is 'When the code was reviewed.';
comment on column code_review.updated_at is 'Equal to created_at: a review does not change.';
comment on column code_review.created_by is 'Who reported it.';
comment on column code_review.updated_by is 'Equal to created_by.';

grant select, insert on code_review to factory_app;
