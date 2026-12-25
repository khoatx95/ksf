-- Following published runs (PRD-013): a run waits for its pull request, CI failures are counted
-- and each publication notes when it was looked at.
alter table pipeline_run drop constraint ck_pipeline_run_state;
alter table pipeline_run add constraint ck_pipeline_run_state
check (run_state in (
    'CREATED', 'WAITING_FOR_AGENT', 'AGENT_WORKING', 'FACTORY_RUNNING',
    'WAITING_FOR_APPROVAL', 'PAUSED', 'WAITING_FOR_MERGE', 'COMPLETED', 'STOPPED'
));

alter table run_publication add column unreviewed_commit varchar(64);
alter table run_publication add column checked_at timestamptz;
alter table run_publication add column check_due_at timestamptz;

comment on column run_publication.unreviewed_commit is 'Commit added by hand that the team reviews.';
comment on column run_publication.checked_at is 'When the pull request was last looked at.';
comment on column run_publication.check_due_at is 'When word last came that something happened.';

grant update (unreviewed_commit, checked_at, check_due_at) on run_publication to factory_app;

create index ix_run_publication_repository on run_publication (repository);

create table run_check_failure (
    run_id uuid not null,
    commit_sha varchar(64) not null,
    ci_check_name varchar(255) not null,
    ci_reference varchar(100) not null,
    project_id uuid not null,
    rerun_asked boolean not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_check_failure primary key (run_id, commit_sha, ci_check_name, ci_reference),
    constraint fk_run_check_failure_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_check_failure is 'Failures of CI checks on the commits the factory published.';
comment on column run_check_failure.run_id is 'The run.';
comment on column run_check_failure.commit_sha is 'The commit the check ran on.';
comment on column run_check_failure.ci_check_name is 'Name of the check.';
comment on column run_check_failure.ci_reference is 'What tells one failure from another.';
comment on column run_check_failure.project_id is 'Its project.';
comment on column run_check_failure.rerun_asked is 'Whether nothing is left to ask for a rerun.';
comment on column run_check_failure.created_at is 'When the failure was heard of.';
comment on column run_check_failure.updated_at is 'When it last changed.';
comment on column run_check_failure.created_by is 'The factory.';
comment on column run_check_failure.updated_by is 'The factory.';

grant select, insert on run_check_failure to factory_app;
grant update (rerun_asked, updated_at, updated_by) on run_check_failure to factory_app;
