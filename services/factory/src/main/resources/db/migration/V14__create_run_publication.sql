-- What was published for each run (PRD-012). The row is rewritten as publishing goes on.
create table run_publication (
    run_id uuid not null,
    project_id uuid not null,
    repository varchar(140) not null,
    branch_name varchar(100) not null,
    code_version_number integer not null,
    confirmed_commit varchar(64),
    pending_commit varchar(64),
    base_commit varchar(64),
    publication_state varchar(20) not null,
    pull_number integer,
    pull_url varchar(500),
    problem varchar(4000),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_publication primary key (run_id),
    constraint fk_run_publication_run foreign key (run_id) references pipeline_run (id),
    constraint ck_run_publication_state check (
        publication_state in ('PUBLISHING', 'PUBLISHED', 'CONFLICTED', 'BLOCKED')
    )
);

comment on table run_publication is 'The branch and pull request published for a run.';
comment on column run_publication.run_id is 'The run.';
comment on column run_publication.project_id is 'Its project.';
comment on column run_publication.repository is 'The repository published to, as owner/name.';
comment on column run_publication.branch_name is 'The branch of the run.';
comment on column run_publication.code_version_number is 'Code version of the latest commit.';
comment on column run_publication.confirmed_commit is 'Commit the branch was last seen to hold.';
comment on column run_publication.pending_commit is 'Commit the factory last made.';
comment on column run_publication.base_commit is 'Commit of main that it was made on.';
comment on column run_publication.publication_state is 'How far publishing got.';
comment on column run_publication.pull_number is 'Number of the pull request.';
comment on column run_publication.pull_url is 'Where people read the pull request.';
comment on column run_publication.problem is 'Why publishing did not go on.';
comment on column run_publication.created_at is 'When publishing began.';
comment on column run_publication.updated_at is 'When it last changed.';
comment on column run_publication.created_by is 'The factory.';
comment on column run_publication.updated_by is 'The factory.';

grant select, insert on run_publication to factory_app;
grant update (
    repository, branch_name, code_version_number, confirmed_commit, pending_commit, base_commit,
    publication_state, pull_number, pull_url, problem, updated_at, updated_by
) on run_publication to factory_app;
