-- The project each run starts from: the files of one starter version and of the approved design
-- (PRD-007). Written once; factory_app never changes or deletes it.
create table run_scaffold (
    run_id uuid not null,
    project_id uuid not null,
    starter_id varchar(100) not null,
    starter_version varchar(20) not null,
    locked_paths text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_scaffold primary key (run_id),
    constraint fk_run_scaffold_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_scaffold is 'The starter a run is built from, fixed when the run gets it.';
comment on column run_scaffold.run_id is 'The run.';
comment on column run_scaffold.project_id is 'The project of the run.';
comment on column run_scaffold.starter_id is 'The approved starter.';
comment on column run_scaffold.starter_version is 'Its version.';
comment on column run_scaffold.locked_paths is 'What the agent may not change, one path per line.';
comment on column run_scaffold.created_at is 'When the project was scaffolded.';
comment on column run_scaffold.updated_at is 'Equal to created_at: scaffolds never change.';
comment on column run_scaffold.created_by is 'Who scaffolded it.';
comment on column run_scaffold.updated_by is 'Equal to created_by: scaffolds never change.';

create table scaffold_file (
    run_id uuid not null,
    file_path varchar(300) not null,
    file_text text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_scaffold_file primary key (run_id, file_path),
    constraint fk_scaffold_file_scaffold foreign key (run_id) references run_scaffold (run_id)
);

comment on table scaffold_file is 'One file of a scaffolded project.';
comment on column scaffold_file.run_id is 'The run.';
comment on column scaffold_file.file_path is 'Path from the root of the project.';
comment on column scaffold_file.file_text is 'Content of the file.';
comment on column scaffold_file.created_at is 'When the project was scaffolded.';
comment on column scaffold_file.updated_at is 'Equal to created_at: scaffolds never change.';
comment on column scaffold_file.created_by is 'Who scaffolded it.';
comment on column scaffold_file.updated_by is 'Equal to created_by: scaffolds never change.';

grant select, insert on run_scaffold to factory_app;
grant select, insert on scaffold_file to factory_app;
