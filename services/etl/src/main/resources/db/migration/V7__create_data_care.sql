-- How each dataset did by its quality rules, and the requests to erase a person (PRD-023).
create table quality_result (
    dataset_name varchar(63) not null,
    rule_name varchar(30) not null,
    rule_severity varchar(10) not null,
    is_met boolean not null,
    measured_value bigint not null,
    limit_value bigint not null,
    checked_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_quality_result primary key (dataset_name, rule_name),
    constraint ck_quality_result_rule_severity check (rule_severity in ('BLOCKING', 'WARNING'))
);

comment on table quality_result is 'What the last check of each quality rule found.';
comment on column quality_result.dataset_name is 'The dataset that was checked.';
comment on column quality_result.rule_name is 'The rule: fresh, rows, unique, required, complete-run or unique-in-run.';
comment on column quality_result.rule_severity is 'BLOCKING keeps the data from readers, WARNING only tells the owner.';
comment on column quality_result.is_met is 'Whether it was met; for the rule fresh it depends on the time too.';
comment on column quality_result.measured_value is 'What was counted, or when the latest record came, in seconds.';
comment on column quality_result.limit_value is 'What the rule allows: rows, or seconds.';
comment on column quality_result.checked_at is 'When it was checked.';
comment on column quality_result.created_at is 'When it was checked first.';
comment on column quality_result.updated_at is 'When it was checked last.';
comment on column quality_result.created_by is 'Always etl, as no person writes here.';
comment on column quality_result.updated_by is 'Always etl, as no person writes here.';

grant select, insert, update on quality_result to etl_app;

create table erasure_request (
    id uuid not null,
    person_kind varchar(63) not null,
    person_identifier varchar(200),
    requested_at timestamptz not null,
    checked_at timestamptz,
    completed_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_erasure_request primary key (id),
    constraint ck_erasure_request_person_identifier
    check ((completed_at is null) = (person_identifier is not null))
);

create unique index uk_erasure_request_person_kind_person_identifier
on erasure_request (person_kind, person_identifier)
where completed_at is null;
create index ix_erasure_request_time on erasure_request (requested_at, id);

comment on table erasure_request is 'Requests to erase a person from every store; kept for 365 days after.';
comment on column erasure_request.id is 'Identifier of the request.';
comment on column erasure_request.person_kind is 'What kind of person, such as customer.';
comment on column erasure_request.person_identifier is 'Whom to erase; gone once the request is complete.';
comment on column erasure_request.requested_at is 'When it was asked for; it must be complete 14 days later.';
comment on column erasure_request.checked_at is 'When the stores were last searched for the person.';
comment on column erasure_request.completed_at is 'When a search found nothing in any store any more.';
comment on column erasure_request.created_at is 'When the row was written.';
comment on column erasure_request.updated_at is 'When the row last changed.';
comment on column erasure_request.created_by is 'Subject of the administrator who asked for it.';
comment on column erasure_request.updated_by is 'Who changed the row last; etl for the service itself.';

grant select, insert, update, delete on erasure_request to etl_app;

create table erasure_result (
    request_id uuid not null,
    store_name varchar(63) not null,
    erased_count bigint not null,
    is_clean boolean not null,
    checked_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_erasure_result primary key (request_id, store_name),
    constraint fk_erasure_result_request_id
    foreign key (request_id) references erasure_request (id) on delete cascade,
    constraint ck_erasure_result_erased_count check (erased_count >= 0)
);

comment on table erasure_result is 'What an erasure request did in each store.';
comment on column erasure_result.request_id is 'The request.';
comment on column erasure_result.store_name is 'The store, as stores.yaml names it.';
comment on column erasure_result.erased_count is 'How many records of the person were erased there so far.';
comment on column erasure_result.is_clean is 'Whether the last search found nothing there.';
comment on column erasure_result.checked_at is 'When the store was last searched.';
comment on column erasure_result.created_at is 'When it was searched first.';
comment on column erasure_result.updated_at is 'When it was searched last.';
comment on column erasure_result.created_by is 'Always etl, as no person writes here.';
comment on column erasure_result.updated_by is 'Always etl, as no person writes here.';

grant select, insert, update, delete on erasure_result to etl_app;
