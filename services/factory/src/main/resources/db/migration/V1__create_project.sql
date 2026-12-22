-- Projects and their members (PRD-001). The runtime role factory_app gets only what the service needs.
create table project (
    id uuid not null,
    project_name varchar(100) not null,
    requires_second_approver boolean not null,
    row_version bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_project primary key (id),
    constraint uk_project_name unique (project_name)
);

comment on table project is 'A project: the boundary of isolation between teams.';
comment on column project.id is 'Identifier of the project.';
comment on column project.project_name is 'Name, unique across the factory.';
comment on column project.requires_second_approver is 'Whether approvals need a second approver.';
comment on column project.row_version is 'Incremented by every change; detects concurrent changes.';
comment on column project.created_at is 'When the project was created.';
comment on column project.updated_at is 'When the project or its members last changed.';
comment on column project.created_by is 'Subject of the person who created the project.';
comment on column project.updated_by is 'Subject of the person who last changed it.';

create table project_member (
    project_id uuid not null,
    member_subject varchar(255) not null,
    member_role varchar(20) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_project_member primary key (project_id, member_subject, member_role),
    constraint fk_project_member_project foreign key (project_id) references project (id),
    constraint ck_project_member_role check (member_role in ('ADMINISTRATOR', 'APPROVER', 'DEVELOPER'))
);

create index ix_project_member_subject on project_member (member_subject, project_id);

comment on table project_member is 'One role of one person in one project.';
comment on column project_member.project_id is 'The project.';
comment on column project_member.member_subject is 'Subject (sub claim) of the single sign-on token.';
comment on column project_member.member_role is 'ADMINISTRATOR, APPROVER or DEVELOPER.';
comment on column project_member.created_at is 'When the role was granted.';
comment on column project_member.updated_at is 'When the row last changed.';
comment on column project_member.created_by is 'Subject of the person who granted the role.';
comment on column project_member.updated_by is 'Subject of the person who last changed the row.';

grant usage on schema public to factory_app;
grant select, insert, update on project to factory_app;
grant select, insert, delete on project_member to factory_app;
