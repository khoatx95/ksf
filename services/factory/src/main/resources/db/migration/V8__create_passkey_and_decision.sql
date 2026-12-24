-- Passkeys, their challenges and the decisions they confirm (PRD-006, DEC-021). factory_app never
-- changes or deletes a decision, and never deletes a passkey: removing one marks it.
create table passkey (
    id uuid not null,
    holder_subject varchar(255) not null,
    passkey_name varchar(100) not null,
    credential_id bytea not null,
    public_key bytea not null,
    sign_count bigint not null,
    last_used_at timestamptz,
    removed_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_passkey primary key (id),
    constraint uk_passkey_credential unique (credential_id)
);

create index ix_passkey_holder on passkey (holder_subject, created_at);

comment on table passkey is 'The public part of a passkey; the private key stays with the person.';
comment on column passkey.id is 'Identifier of the passkey.';
comment on column passkey.holder_subject is 'Subject of the person who registered it.';
comment on column passkey.passkey_name is 'Name the person gave it.';
comment on column passkey.credential_id is 'Identifier the authenticator gave the credential.';
comment on column passkey.public_key is 'Public key of the credential, in COSE form.';
comment on column passkey.sign_count is 'Use counter of the authenticator; 0 when it has none.';
comment on column passkey.last_used_at is 'When it last confirmed a decision.';
comment on column passkey.removed_at is 'When its person removed it; a removed one confirms nothing.';
comment on column passkey.created_at is 'When it was registered.';
comment on column passkey.updated_at is 'When it was last used or removed.';
comment on column passkey.created_by is 'Subject of the person who registered it.';
comment on column passkey.updated_by is 'Subject of the person who last changed it.';

create table passkey_challenge (
    id uuid not null,
    holder_subject varchar(255) not null,
    challenge_bytes bytea not null,
    run_id uuid,
    decision varchar(10),
    digest_sha256 varchar(64),
    expires_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_passkey_challenge primary key (id),
    constraint fk_passkey_challenge_run foreign key (run_id) references pipeline_run (id),
    constraint ck_passkey_challenge_decision check (decision in ('APPROVE', 'REJECT'))
);

create index ix_passkey_challenge_expires on passkey_challenge (expires_at);

comment on table passkey_challenge is 'A challenge an authenticator signs once; deleted when used.';
comment on column passkey_challenge.id is 'Identifier of the challenge.';
comment on column passkey_challenge.holder_subject is 'Subject of the person it was issued to.';
comment on column passkey_challenge.challenge_bytes is 'The value to sign.';
comment on column passkey_challenge.run_id is 'The run a decision is about; null for a registration.';
comment on column passkey_challenge.decision is 'APPROVE or REJECT; null for a registration.';
comment on column passkey_challenge.digest_sha256 is 'Digest the decision is about; null otherwise.';
comment on column passkey_challenge.expires_at is 'Five minutes after it was issued.';
comment on column passkey_challenge.created_at is 'When it was issued.';
comment on column passkey_challenge.updated_at is 'Equal to created_at: rows never change.';
comment on column passkey_challenge.created_by is 'Subject of the person it was issued to.';
comment on column passkey_challenge.updated_by is 'Equal to created_by: rows never change.';

create table run_decision (
    id uuid not null,
    run_id uuid not null,
    project_id uuid not null,
    design_version_number integer not null,
    decision varchar(10) not null,
    digest_sha256 varchar(64) not null,
    approver_subject varchar(255) not null,
    completes_approval boolean not null,
    credential_id bytea not null,
    client_data bytea not null,
    authenticator_data bytea not null,
    signature bytea not null,
    public_key bytea not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_decision primary key (id),
    constraint uk_run_decision unique
    (run_id, design_version_number, approver_subject, decision, completes_approval),
    constraint fk_run_decision_run foreign key (run_id) references pipeline_run (id),
    constraint fk_run_decision_design foreign key (project_id, design_version_number)
    references design_version (project_id, version_number),
    constraint ck_run_decision_decision check (decision in ('APPROVE', 'REJECT'))
);

create index ix_run_decision_project on run_decision (project_id, design_version_number);

comment on table run_decision is 'One decision of one person on one design, with its signature.';
comment on column run_decision.id is 'Identifier of the decision.';
comment on column run_decision.run_id is 'The run.';
comment on column run_decision.project_id is 'The project of the run.';
comment on column run_decision.design_version_number is 'The design version decided on.';
comment on column run_decision.decision is 'APPROVE or REJECT.';
comment on column run_decision.digest_sha256 is 'Digest of the content decided on.';
comment on column run_decision.approver_subject is 'Subject of the person who decided.';
comment on column run_decision.completes_approval is 'Whether it was the last approval needed.';
comment on column run_decision.credential_id is 'The passkey credential that signed.';
comment on column run_decision.client_data is 'Signed client data, which contains the challenge.';
comment on column run_decision.authenticator_data is 'Signed authenticator data.';
comment on column run_decision.signature is 'Signature of the authenticator.';
comment on column run_decision.public_key is 'Public key that verifies the signature, in COSE form.';
comment on column run_decision.created_at is 'When the decision was taken.';
comment on column run_decision.updated_at is 'Equal to created_at: decisions never change.';
comment on column run_decision.created_by is 'Subject of the person who decided.';
comment on column run_decision.updated_by is 'Equal to created_by: decisions never change.';

grant select, insert on passkey to factory_app;
grant update (sign_count, last_used_at, removed_at, updated_at, updated_by) on passkey to factory_app;
grant select, insert, delete on passkey_challenge to factory_app;
grant select, insert on run_decision to factory_app;
