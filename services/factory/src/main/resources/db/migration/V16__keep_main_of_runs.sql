-- What `main` of a project's repository held when a run took it (PRD-014), so that the run knows
-- what changed there since. Written once; factory_app never changes or deletes it.
create table run_main (
    run_id uuid not null,
    main_number integer not null,
    project_id uuid not null,
    redo_number integer not null,
    commit_sha varchar(64) not null,
    at_scaffold boolean not null,
    reapplied_version integer,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_main primary key (run_id, main_number),
    constraint fk_run_main_run foreign key (run_id) references pipeline_run (id),
    constraint ck_run_main_number check (main_number > 0)
);

comment on table run_main is 'What main held each time a run took it.';
comment on column run_main.run_id is 'The run.';
comment on column run_main.main_number is 'Its count among the times of the run.';
comment on column run_main.project_id is 'The project of the run.';
comment on column run_main.redo_number is 'How often the design had been redone.';
comment on column run_main.commit_sha is 'The commit main was at.';
comment on column run_main.at_scaffold is 'Whether the run was scaffolded from it.';
comment on column run_main.reapplied_version is 'Code version the factory wrote to reapply the run.';
comment on column run_main.created_at is 'When main was taken.';
comment on column run_main.updated_at is 'Same as created_at.';
comment on column run_main.created_by is 'The factory.';
comment on column run_main.updated_by is 'The factory.';

grant select, insert on run_main to factory_app;

create table run_main_file (
    run_id uuid not null,
    main_number integer not null,
    file_path varchar(300) not null,
    content_id varchar(64) not null,
    file_text text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_main_file primary key (run_id, main_number, file_path),
    constraint fk_run_main_file_main foreign key (run_id, main_number)
    references run_main (run_id, main_number)
);

comment on table run_main_file is 'The text files of main at one of those times.';
comment on column run_main_file.run_id is 'The run.';
comment on column run_main_file.main_number is 'Which time of the run.';
comment on column run_main_file.file_path is 'Path in the repository.';
comment on column run_main_file.content_id is 'ID the Git host gives the content.';
comment on column run_main_file.file_text is 'The text.';
comment on column run_main_file.created_at is 'When main was taken.';
comment on column run_main_file.updated_at is 'Same as created_at.';
comment on column run_main_file.created_by is 'The factory.';
comment on column run_main_file.updated_by is 'The factory.';

grant select, insert on run_main_file to factory_app;
