-- The orchestrator's state (PRD-016): jobs, their schedules and cursors, and the runs with their
-- history. It lives only here, so any worker can continue what another one began.
create table job (
    job_name varchar(71) not null,
    current_version integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job primary key (job_name),
    constraint ck_job_current_version check (current_version >= 1)
);

comment on table job is 'A job that administrators define; the jobs of sources come from the source registry.';
comment on column job.job_name is 'Unique name.';
comment on column job.current_version is 'The version in force; detects concurrent changes.';
comment on column job.created_at is 'When the row was written.';
comment on column job.updated_at is 'When the row last changed.';
comment on column job.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_version (
    job_name varchar(71) not null,
    version_no integer not null,
    job_kind varchar(30) not null,
    schedule_cron varchar(100),
    depends_on jsonb not null,
    job_options jsonb not null,
    is_enabled boolean not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_version primary key (job_name, version_no),
    constraint fk_job_version_job foreign key (job_name) references job (job_name),
    constraint ck_job_version_starter check (schedule_cron is null or depends_on = '[]'::jsonb)
);

comment on table job_version is 'One definition of a job; a change adds a row, none is ever changed.';
comment on column job_version.job_name is 'The job.';
comment on column job_version.version_no is 'Counts from 1 for each job.';
comment on column job_version.job_kind is 'What the job does.';
comment on column job_version.schedule_cron is 'When it runs: a cron expression of five fields, in UTC.';
comment on column job_version.depends_on is 'The names of the jobs whose completed runs it reads.';
comment on column job_version.job_options is 'Settings of the module that runs the job.';
comment on column job_version.is_enabled is 'Whether the job starts by itself.';
comment on column job_version.created_at is 'When the row was written.';
comment on column job_version.updated_at is 'When the row last changed.';
comment on column job_version.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_version.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_schedule (
    job_name varchar(71) not null,
    schedule_cron varchar(100) not null,
    next_fire_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_schedule primary key (job_name)
);

comment on table job_schedule is 'When each scheduled job runs next.';
comment on column job_schedule.job_name is 'The job.';
comment on column job_schedule.schedule_cron is 'The expression that the next time was computed from.';
comment on column job_schedule.next_fire_at is 'The next time; earlier than now while a run is due.';
comment on column job_schedule.created_at is 'When the row was written.';
comment on column job_schedule.updated_at is 'When the row last changed.';
comment on column job_schedule.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_schedule.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_cursor (
    job_name varchar(71) not null,
    cursor_position varchar(4000),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_cursor primary key (job_name)
);

comment on table job_cursor is 'How far each job has read its source.';
comment on column job_cursor.job_name is 'The job.';
comment on column job_cursor.cursor_position is 'What the module of the source continues from; null for the beginning.';
comment on column job_cursor.created_at is 'When the row was written.';
comment on column job_cursor.updated_at is 'When the row last changed.';
comment on column job_cursor.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_cursor.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_run (
    id uuid not null,
    job_name varchar(71) not null,
    definition_version integer not null,
    job_kind varchar(30) not null,
    trigger_kind varchar(20) not null,
    range_from date,
    range_to date,
    run_state varchar(20) not null,
    committed_steps integer not null,
    step_checkpoint text,
    failed_attempts integer not null,
    failure_reason varchar(1000),
    scheduled_for timestamptz,
    started_at timestamptz,
    finished_at timestamptz,
    worker_name varchar(200),
    lease_token uuid,
    lease_until timestamptz,
    step_began_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_run primary key (id),
    constraint ck_job_run_state check (
        run_state in ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'STOPPED')
    ),
    constraint ck_job_run_lease check (
        (run_state = 'RUNNING') = (lease_token is not null)
    ),
    constraint ck_job_run_range check (
        (trigger_kind = 'BACKFILL') = (range_from is not null)
        and (range_from is null) = (range_to is null)
    )
);

-- At most one live run per job, whatever the number of schedulers (FR-002).
create unique index uk_job_run_live on job_run (job_name) where run_state in ('QUEUED', 'RUNNING');
create index ix_job_run_job on job_run (job_name, created_at, id);
create index ix_job_run_live on job_run (run_state, created_at) where run_state in ('QUEUED', 'RUNNING');

comment on table job_run is 'One execution of a job.';
comment on column job_run.id is 'Identifier of the run.';
comment on column job_run.job_name is 'The job.';
comment on column job_run.definition_version is 'The version of the job or source that the run uses.';
comment on column job_run.job_kind is 'What the job does; workers take the kinds they can run.';
comment on column job_run.trigger_kind is 'Why the run exists.';
comment on column job_run.range_from is 'First day of a backfill.';
comment on column job_run.range_to is 'Last day of a backfill.';
comment on column job_run.run_state is 'Its state in the state machine of PRD-016.';
comment on column job_run.committed_steps is 'The steps whose output is kept.';
comment on column job_run.step_checkpoint is 'What the last committed step left for the next one.';
comment on column job_run.failed_attempts is 'The failed attempts of the step under way.';
comment on column job_run.failure_reason is 'Why the last attempt failed.';
comment on column job_run.scheduled_for is 'The time of the schedule that the run answers.';
comment on column job_run.started_at is 'When a worker first took it.';
comment on column job_run.finished_at is 'When it ended.';
comment on column job_run.worker_name is 'The worker that holds it.';
comment on column job_run.lease_token is 'The lease of that worker; a result without it is not kept.';
comment on column job_run.lease_until is 'When the run is given to another worker unless renewed.';
comment on column job_run.step_began_at is 'When the step under way began.';
comment on column job_run.created_at is 'When the row was written.';
comment on column job_run.updated_at is 'When the row last changed.';
comment on column job_run.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_run.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_run_input (
    run_id uuid not null,
    input_run_id uuid not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_run_input primary key (run_id, input_run_id),
    constraint fk_job_run_input_run foreign key (run_id) references job_run (id),
    constraint fk_job_run_input_input foreign key (input_run_id) references job_run (id)
);

create index ix_job_run_input_input on job_run_input (input_run_id);

comment on table job_run_input is 'The completed runs that a run reads (PRD-016 FR-007).';
comment on column job_run_input.run_id is 'The reading run.';
comment on column job_run_input.input_run_id is 'The run whose output it reads.';
comment on column job_run_input.created_at is 'When the row was written.';
comment on column job_run_input.updated_at is 'When the row last changed.';
comment on column job_run_input.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_run_input.updated_by is 'Who changed it last: a caller, or the service itself.';

create table job_run_transition (
    run_id uuid not null,
    entry_no integer not null,
    from_state varchar(20) not null,
    event_name varchar(30) not null,
    to_state varchar(20) not null,
    actor_subject varchar(255) not null,
    transition_note varchar(1000),
    occurred_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_job_run_transition primary key (run_id, entry_no),
    constraint fk_job_run_transition_run foreign key (run_id) references job_run (id)
);

comment on table job_run_transition is 'The history of the runs.';
comment on column job_run_transition.run_id is 'The run.';
comment on column job_run_transition.entry_no is 'Counts from 1 for each run.';
comment on column job_run_transition.from_state is 'State before.';
comment on column job_run_transition.event_name is 'What moved the run.';
comment on column job_run_transition.to_state is 'State after.';
comment on column job_run_transition.actor_subject is 'Subject of the caller, or the service itself.';
comment on column job_run_transition.transition_note is 'Why, when there is more to say.';
comment on column job_run_transition.occurred_at is 'When it happened.';
comment on column job_run_transition.created_at is 'When the row was written.';
comment on column job_run_transition.updated_at is 'When the row last changed.';
comment on column job_run_transition.created_by is 'Subject of the caller, or the service itself, that added the row.';
comment on column job_run_transition.updated_by is 'Who changed it last: a caller, or the service itself.';

grant select, insert, update on job to etl_app;
grant select, insert on job_version to etl_app;
grant select, insert, update on job_schedule to etl_app;
grant select, insert, update on job_cursor to etl_app;
grant select, insert, update on job_run to etl_app;
grant select, insert on job_run_input to etl_app;
grant select, insert on job_run_transition to etl_app;
