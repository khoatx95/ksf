create table dead_letter_replay (
    dataset_name varchar(63) not null,
    letter_offset bigint not null,
    failed_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_dead_letter_replay primary key (dataset_name, letter_offset, failed_at)
);

comment on table dead_letter_replay is 'The dead letters that were replayed; each at most once.';
comment on column dead_letter_replay.dataset_name is 'The dataset of the event.';
comment on column dead_letter_replay.letter_offset is 'The offset of the letter in its dead-letter topic.';
comment on column dead_letter_replay.failed_at is 'When it was set aside; tells letters of a recreated topic apart.';
comment on column dead_letter_replay.created_at is 'When the letter was replayed.';
comment on column dead_letter_replay.updated_at is 'When the row last changed.';
comment on column dead_letter_replay.created_by is 'Subject of the operator that replayed the letter.';
comment on column dead_letter_replay.updated_by is 'Subject of the caller that changed the row last.';

grant select, insert on dead_letter_replay to etl_app;
