-- The append-only audit trail (PRD-001 FR-005). factory_app may add and read events, never change or
-- delete them.
create table audit_event (
    id uuid not null,
    project_id uuid not null,
    actor_subject varchar(255) not null,
    action_name varchar(50) not null,
    target_resource varchar(100) not null,
    occurred_at timestamptz not null,
    trace_id varchar(32) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_audit_event primary key (id),
    constraint fk_audit_event_project foreign key (project_id) references project (id)
);

create index ix_audit_event_project_time on audit_event (project_id, occurred_at);

comment on table audit_event is 'Who changed what; kept at least 365 days and never changed.';
comment on column audit_event.id is 'Identifier of the event.';
comment on column audit_event.project_id is 'The project that changed.';
comment on column audit_event.actor_subject is 'Subject of the person who made the change.';
comment on column audit_event.action_name is 'What happened, such as PROJECT_CREATED.';
comment on column audit_event.target_resource is 'The changed resource.';
comment on column audit_event.occurred_at is 'When the change happened.';
comment on column audit_event.trace_id is 'W3C trace ID of the request that made the change.';
comment on column audit_event.created_at is 'When the row was written.';
comment on column audit_event.updated_at is 'Equal to created_at: events never change.';
comment on column audit_event.created_by is 'Subject of the person who made the change.';
comment on column audit_event.updated_by is 'Equal to created_by: events never change.';

grant select, insert on audit_event to factory_app;
