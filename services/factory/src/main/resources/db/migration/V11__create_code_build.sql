-- The builds of code versions in the sandbox (PRD-009). factory_app adds builds and records their
-- progress; it never deletes them.
create table code_build (
    id uuid not null,
    project_id uuid not null,
    run_id uuid not null,
    version_number integer not null,
    build_status varchar(20) not null,
    available_at timestamptz not null,
    claimed_at timestamptz,
    heartbeat_at timestamptz,
    finished_at timestamptz,
    errors text not null,
    missing_libraries text not null,
    build_log text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_code_build primary key (id),
    constraint fk_code_build_run foreign key (run_id) references pipeline_run (id),
    constraint ck_code_build_status check (
        build_status in ('QUEUED', 'CLAIMED', 'PASSED', 'FAILED', 'LIBRARY_MISSING', 'OUTAGE')
    )
);

create index ix_code_build_run on code_build (run_id, version_number);
create index ix_code_build_queued on code_build (available_at) where build_status = 'QUEUED';

comment on table code_build is 'One attempt to build a code version in the sandbox.';
comment on column code_build.id is 'Identifier of the attempt, which the sandbox runner gets.';
comment on column code_build.project_id is 'The project.';
comment on column code_build.run_id is 'The run.';
comment on column code_build.version_number is 'The code version that is built.';
comment on column code_build.build_status is 'QUEUED, CLAIMED, PASSED, FAILED, LIBRARY_MISSING or OUTAGE.';
comment on column code_build.available_at is 'From when the runner may take it.';
comment on column code_build.claimed_at is 'When the runner took it.';
comment on column code_build.heartbeat_at is 'When the runner last said that it holds it.';
comment on column code_build.finished_at is 'When it ended.';
comment on column code_build.errors is 'The errors to read first, one per line.';
comment on column code_build.missing_libraries is 'Libraries the mirror did not have, one per line.';
comment on column code_build.build_log is 'The end of the build''s log.';
comment on column code_build.created_at is 'When the attempt was queued.';
comment on column code_build.updated_at is 'When it last changed.';
comment on column code_build.created_by is 'Who queued it.';
comment on column code_build.updated_by is 'Who last changed it.';

create table sandbox_runner (
    id integer not null,
    seen_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_sandbox_runner primary key (id),
    constraint ck_sandbox_runner_single check (id = 1)
);

comment on table sandbox_runner is 'When the sandbox runner last asked for work; one row.';
comment on column sandbox_runner.id is 'Always 1.';
comment on column sandbox_runner.seen_at is 'When it last asked.';
comment on column sandbox_runner.created_at is 'When it first asked.';
comment on column sandbox_runner.updated_at is 'Equal to seen_at.';
comment on column sandbox_runner.created_by is 'The runner.';
comment on column sandbox_runner.updated_by is 'The runner.';

grant select, insert, update on code_build to factory_app;
grant select, insert, update on sandbox_runner to factory_app;
