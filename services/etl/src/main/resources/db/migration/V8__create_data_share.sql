-- Published data that recipients may read for a time, and who read what (PRD-026 FR-005 to FR-007).
create table data_share (
    share_name varchar(63) not null,
    recipient_name varchar(63) not null,
    dataset_names text not null,
    share_purpose varchar(255) not null,
    owner_name varchar(255) not null,
    starts_on date not null,
    ends_on date not null,
    revoked_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_data_share primary key (share_name),
    constraint ck_data_share_ends_on check (ends_on > starts_on and ends_on <= starts_on + 365)
);

comment on table data_share is 'Every share that the service applied; one that is not in its files any more has ended.';
comment on column data_share.share_name is 'Name of its file.';
comment on column data_share.recipient_name is 'The client of the recipient in Keycloak.';
comment on column data_share.dataset_names is 'The datasets, separated by commas.';
comment on column data_share.share_purpose is 'What the recipient uses the data for.';
comment on column data_share.owner_name is 'Who answers for the share.';
comment on column data_share.starts_on is 'The first day of access (UTC).';
comment on column data_share.ends_on is 'The first day without access (UTC).';
comment on column data_share.revoked_at is 'When it was ended before its time; null when it was not.';
comment on column data_share.created_at is 'When it was applied first.';
comment on column data_share.updated_at is 'When the row last changed.';
comment on column data_share.created_by is 'Always etl, as the file makes the share.';
comment on column data_share.updated_by is 'Who changed the row last; an administrator when it was revoked.';

grant select, insert, update on data_share to etl_app;

create table data_access (
    client_name varchar(255) not null,
    dataset_name varchar(63) not null,
    accessed_at timestamptz not null,
    request_count bigint not null,
    record_count bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_data_access primary key (client_name, accessed_at, dataset_name),
    constraint ck_data_access_request_count check (request_count > 0),
    constraint ck_data_access_record_count check (record_count >= 0)
);

create index ix_data_access_accessed_at on data_access (accessed_at);

comment on table data_access is 'What each client read through the data API, minute by minute, for 400 days.';
comment on column data_access.client_name is 'The client in Keycloak.';
comment on column data_access.dataset_name is 'The dataset.';
comment on column data_access.accessed_at is 'The minute.';
comment on column data_access.request_count is 'How many pages it read in the minute.';
comment on column data_access.record_count is 'How many records they had together.';
comment on column data_access.created_at is 'When the first page was read.';
comment on column data_access.updated_at is 'When the last page was read.';
comment on column data_access.created_by is 'Always etl, as no person writes here.';
comment on column data_access.updated_by is 'Always etl, as no person writes here.';

grant select, insert, update, delete on data_access to etl_app;
