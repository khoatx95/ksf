-- Claims of agents on runs and what people and agents write on a change (PRD-004, DEC-020).
create table run_claim (
    run_id uuid not null,
    project_id uuid not null,
    claim_id uuid not null,
    holder_subject varchar(255) not null,
    holder_session varchar(255) not null,
    claimed_at timestamptz not null,
    expires_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_claim primary key (run_id),
    constraint uk_run_claim_id unique (claim_id),
    constraint fk_run_claim_run foreign key (run_id) references pipeline_run (id)
);

create index ix_run_claim_expires on run_claim (expires_at);
create index ix_run_claim_holder on run_claim (project_id, holder_subject);

comment on table run_claim is 'The right of one agent to work on a run; removed when the work ends.';
comment on column run_claim.run_id is 'The claimed run.';
comment on column run_claim.project_id is 'The project of the run.';
comment on column run_claim.claim_id is 'Secret the holder presents to submit.';
comment on column run_claim.holder_subject is 'Subject of the person the agent acts for.';
comment on column run_claim.holder_session is 'Sign-in session of the agent; its calls renew the claim.';
comment on column run_claim.claimed_at is 'When the agent took the run.';
comment on column run_claim.expires_at is 'When the claim ends without a further call of its holder.';
comment on column run_claim.created_at is 'When the claim was recorded.';
comment on column run_claim.updated_at is 'When it was last renewed.';
comment on column run_claim.created_by is 'Subject of the holder.';
comment on column run_claim.updated_by is 'Subject of the holder.';

alter table run_transition add column note varchar(4000);

comment on column run_transition.note is 'What the person or agent wrote with the change, such as a problem.';

grant select, insert, delete on run_claim to factory_app;
grant update (expires_at, updated_at, updated_by) on run_claim to factory_app;
