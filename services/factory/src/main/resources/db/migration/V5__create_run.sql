-- Runs of the pipeline, their history and the job queue of factory steps (PRD-003, DEC-019).
create table run_sequence (
    project_id uuid not null,
    last_number integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_sequence primary key (project_id),
    constraint fk_run_sequence_project foreign key (project_id) references project (id)
);

comment on table run_sequence is 'The number of the latest run of each project; its row orders run starts.';
comment on column run_sequence.project_id is 'The project.';
comment on column run_sequence.last_number is 'Number of the latest run; the next one is one higher.';
comment on column run_sequence.created_at is 'When the first run started.';
comment on column run_sequence.updated_at is 'When the latest run started.';
comment on column run_sequence.created_by is 'Subject of the person who started the first run.';
comment on column run_sequence.updated_by is 'Subject of the person who started the latest run.';

create table pipeline_run (
    id uuid not null,
    project_id uuid not null,
    run_number integer not null,
    input_version integer not null,
    run_state varchar(30) not null,
    row_version bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_pipeline_run primary key (id),
    constraint uk_pipeline_run_number unique (project_id, run_number),
    constraint fk_pipeline_run_input foreign key (project_id, input_version)
    references input_version (project_id, version_number),
    constraint ck_pipeline_run_state check (run_state in (
        'CREATED', 'WAITING_FOR_AGENT', 'AGENT_WORKING', 'FACTORY_RUNNING',
        'WAITING_FOR_APPROVAL', 'PAUSED', 'COMPLETED', 'STOPPED'
    ))
);

comment on table pipeline_run is 'One pass of the pipeline for one input version.';
comment on column pipeline_run.id is 'Identifier of the run.';
comment on column pipeline_run.project_id is 'The project.';
comment on column pipeline_run.run_number is 'Number of the run within the project, from 1.';
comment on column pipeline_run.input_version is 'The input version the run started from.';
comment on column pipeline_run.run_state is 'State of the run in the state machine of PRD-003.';
comment on column pipeline_run.row_version is 'Incremented by every transition; detects concurrent changes.';
comment on column pipeline_run.created_at is 'When the run was started.';
comment on column pipeline_run.updated_at is 'When its state last changed.';
comment on column pipeline_run.created_by is 'Subject of the person who started it.';
comment on column pipeline_run.updated_by is 'Who last changed its state.';

create table run_transition (
    run_id uuid not null,
    transition_number bigint not null,
    from_state varchar(30) not null,
    event_name varchar(30) not null,
    to_state varchar(30) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_transition primary key (run_id, transition_number),
    constraint fk_run_transition_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_transition is 'The history of a run; entries are added and never changed.';
comment on column run_transition.run_id is 'The run.';
comment on column run_transition.transition_number is 'Version of the run after this change.';
comment on column run_transition.from_state is 'State before the event.';
comment on column run_transition.event_name is 'What happened.';
comment on column run_transition.to_state is 'State after the event.';
comment on column run_transition.created_at is 'When the change happened.';
comment on column run_transition.updated_at is 'Equal to created_at: entries never change.';
comment on column run_transition.created_by is 'Who made the change.';
comment on column run_transition.updated_by is 'Equal to created_by: entries never change.';

create table run_job (
    id uuid not null,
    run_id uuid not null,
    project_id uuid not null,
    step_name varchar(40) not null,
    job_status varchar(20) not null,
    available_at timestamptz not null,
    lease_token uuid,
    worker_id uuid,
    claimed_at timestamptz,
    leased_until timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_job primary key (id),
    constraint fk_run_job_run foreign key (run_id) references pipeline_run (id),
    constraint ck_run_job_status check (job_status in ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'CANCELLED'))
);

create index ix_run_job_queued on run_job (available_at) where job_status = 'QUEUED';
create index ix_run_job_running on run_job (leased_until) where job_status = 'RUNNING';
create index ix_run_job_run on run_job (run_id);

comment on table run_job is 'One factory step to run: the job queue.';
comment on column run_job.id is 'Identifier of the job.';
comment on column run_job.run_id is 'The run.';
comment on column run_job.project_id is 'The project of the run.';
comment on column run_job.step_name is 'The factory step.';
comment on column run_job.job_status is 'QUEUED, RUNNING, DONE, FAILED or CANCELLED.';
comment on column run_job.available_at is 'From when a queued job may be taken.';
comment on column run_job.lease_token is 'Changes with every claim; only its holder ends the job.';
comment on column run_job.worker_id is 'The service instance that holds the job.';
comment on column run_job.claimed_at is 'When the current holder took the job.';
comment on column run_job.leased_until is 'When another worker may take the job over.';
comment on column run_job.created_at is 'When the job was queued.';
comment on column run_job.updated_at is 'When the job last changed.';
comment on column run_job.created_by is 'Who caused the job.';
comment on column run_job.updated_by is 'Who last changed it.';

create table run_step (
    run_id uuid not null,
    step_name varchar(40) not null,
    failed_attempts integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_step primary key (run_id, step_name),
    constraint fk_run_step_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_step is 'The failed attempts of each step of a run, limited by DEC-019.';
comment on column run_step.run_id is 'The run.';
comment on column run_step.step_name is 'The factory step.';
comment on column run_step.failed_attempts is 'How many attempts failed.';
comment on column run_step.created_at is 'When the first attempt failed.';
comment on column run_step.updated_at is 'When the latest attempt failed.';
comment on column run_step.created_by is 'Who recorded the first failure.';
comment on column run_step.updated_by is 'Who recorded the latest failure.';

grant select, insert, update on run_sequence to factory_app;
grant select, insert on pipeline_run to factory_app;
grant update (run_state, row_version, updated_at, updated_by) on pipeline_run to factory_app;
grant select, insert on run_transition to factory_app;
grant select, insert, update on run_job to factory_app;
grant select, insert, update, delete on run_step to factory_app;
