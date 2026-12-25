-- Code approval, cleared alarms, redone designs and reminders (PRD-011). factory_app never changes
-- or deletes a decision, a cleared alarm or a reminder.
create table code_decision (
    id uuid not null,
    run_id uuid not null,
    project_id uuid not null,
    code_version_number integer not null,
    decision varchar(10) not null,
    design_wrong boolean not null,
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
    constraint pk_code_decision primary key (id),
    constraint uk_code_decision unique
    (run_id, code_version_number, approver_subject, decision, completes_approval),
    constraint fk_code_decision_run foreign key (run_id) references pipeline_run (id),
    constraint fk_code_decision_code foreign key (project_id, code_version_number)
    references code_version (project_id, version_number),
    constraint ck_code_decision_decision check (decision in ('APPROVE', 'REJECT'))
);

comment on table code_decision is 'One decision of one person on one code version, with its signature.';
comment on column code_decision.id is 'Identifier of the decision.';
comment on column code_decision.run_id is 'The run.';
comment on column code_decision.project_id is 'The project of the run.';
comment on column code_decision.code_version_number is 'The code version decided on.';
comment on column code_decision.decision is 'APPROVE or REJECT.';
comment on column code_decision.design_wrong is 'Whether a rejection says that the design is wrong.';
comment on column code_decision.digest_sha256 is 'Digest of the project decided on.';
comment on column code_decision.approver_subject is 'Subject of the person who decided.';
comment on column code_decision.completes_approval is 'Whether it was the last approval needed.';
comment on column code_decision.credential_id is 'The passkey credential that signed.';
comment on column code_decision.client_data is 'Signed client data, which contains the challenge.';
comment on column code_decision.authenticator_data is 'Signed authenticator data.';
comment on column code_decision.signature is 'Signature of the authenticator.';
comment on column code_decision.public_key is 'Public key that verifies the signature, in COSE form.';
comment on column code_decision.created_at is 'When the decision was taken.';
comment on column code_decision.updated_at is 'Equal to created_at: decisions never change.';
comment on column code_decision.created_by is 'Subject of the person who decided.';
comment on column code_decision.updated_by is 'Equal to created_by: decisions never change.';

create table cleared_alarm (
    id uuid not null,
    run_id uuid not null,
    project_id uuid not null,
    alarm_id varchar(100) not null,
    code_version_number integer not null,
    alarm_summary varchar(700) not null,
    reason varchar(4000) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_cleared_alarm primary key (id),
    constraint uk_cleared_alarm unique (run_id, alarm_id, code_version_number),
    constraint fk_cleared_alarm_run foreign key (run_id) references pipeline_run (id)
);

comment on table cleared_alarm is 'A blocking review result that an approver called a false alarm.';
comment on column cleared_alarm.id is 'Identifier of the row.';
comment on column cleared_alarm.run_id is 'The run.';
comment on column cleared_alarm.project_id is 'The project of the run.';
comment on column cleared_alarm.alarm_id is 'The finding, or the weakly tested rule.';
comment on column cleared_alarm.code_version_number is 'The code version looked at.';
comment on column cleared_alarm.alarm_summary is 'What was cleared, as the person saw it.';
comment on column cleared_alarm.reason is 'Why the person called it a false alarm.';
comment on column cleared_alarm.created_at is 'When it was cleared.';
comment on column cleared_alarm.updated_at is 'Equal to created_at: rows never change.';
comment on column cleared_alarm.created_by is 'Subject of the person who cleared it.';
comment on column cleared_alarm.updated_by is 'Equal to created_by: rows never change.';

create table run_redo (
    run_id uuid not null,
    redo_number integer not null,
    code_floor integer not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_redo primary key (run_id, redo_number),
    constraint fk_run_redo_run foreign key (run_id) references pipeline_run (id)
);

comment on table run_redo is 'Each time the design of a run was withdrawn to be done again.';
comment on column run_redo.run_id is 'The run.';
comment on column run_redo.redo_number is 'Counts the redos of the run, from 1.';
comment on column run_redo.code_floor is 'Code versions up to this one belong to a withdrawn design.';
comment on column run_redo.created_at is 'When the design was withdrawn.';
comment on column run_redo.updated_at is 'Equal to created_at: rows never change.';
comment on column run_redo.created_by is 'Subject of the person who asked for it.';
comment on column run_redo.updated_by is 'Equal to created_by: rows never change.';

create table run_reminder (
    id uuid not null,
    run_id uuid not null,
    project_id uuid not null,
    run_number integer not null,
    run_version bigint not null,
    run_state varchar(30) not null,
    reminder_number integer not null,
    waiting_since timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_run_reminder primary key (id),
    constraint uk_run_reminder unique (run_id, run_version, reminder_number),
    constraint fk_run_reminder_run foreign key (run_id) references pipeline_run (id)
);

create index ix_run_reminder_created on run_reminder (created_at);

comment on table run_reminder is 'One reminder about a run that waited for a person.';
comment on column run_reminder.id is 'Identifier of the reminder.';
comment on column run_reminder.run_id is 'The run.';
comment on column run_reminder.project_id is 'The project of the run.';
comment on column run_reminder.run_number is 'Number of the run in its project.';
comment on column run_reminder.run_version is 'Version of the run while it waited.';
comment on column run_reminder.run_state is 'WAITING_FOR_APPROVAL or PAUSED.';
comment on column run_reminder.reminder_number is 'Counts the reminders of this wait, from 1.';
comment on column run_reminder.waiting_since is 'When the run started to wait.';
comment on column run_reminder.created_at is 'When the reminder was made.';
comment on column run_reminder.updated_at is 'Equal to created_at: rows never change.';
comment on column run_reminder.created_by is 'The factory.';
comment on column run_reminder.updated_by is 'The factory.';

create table mail_outbox (
    id uuid not null,
    recipient varchar(254) not null,
    subject varchar(300) not null,
    body_text varchar(2000) not null,
    failed_attempts integer not null,
    due_at timestamptz not null,
    sent_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_mail_outbox primary key (id)
);

create index ix_mail_outbox_due on mail_outbox (due_at) where sent_at is null;

comment on table mail_outbox is 'Mails to send; written with what they are about.';
comment on column mail_outbox.id is 'Identifier of the mail.';
comment on column mail_outbox.recipient is 'Address of the person.';
comment on column mail_outbox.subject is 'Subject line.';
comment on column mail_outbox.body_text is 'Plain text of the mail.';
comment on column mail_outbox.failed_attempts is 'How often sending it failed.';
comment on column mail_outbox.due_at is 'When it may be sent, or taken again.';
comment on column mail_outbox.sent_at is 'When the mail server took it; null while it waits.';
comment on column mail_outbox.created_at is 'When it was written.';
comment on column mail_outbox.updated_at is 'When it was last tried.';
comment on column mail_outbox.created_by is 'The factory.';
comment on column mail_outbox.updated_by is 'The factory.';

create table person_contact (
    holder_subject varchar(255) not null,
    email varchar(254) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(255) not null,
    updated_by varchar(255) not null,
    constraint pk_person_contact primary key (holder_subject)
);

comment on table person_contact is 'The verified address of a signed-in person, for reminders.';
comment on column person_contact.holder_subject is 'Subject of the person.';
comment on column person_contact.email is 'The address their sign-in token named.';
comment on column person_contact.created_at is 'When it was first seen.';
comment on column person_contact.updated_at is 'When it last changed.';
comment on column person_contact.created_by is 'Subject of the person.';
comment on column person_contact.updated_by is 'Subject of the person.';

grant select, insert on code_decision to factory_app;
grant select, insert on cleared_alarm to factory_app;
grant select, insert on run_redo to factory_app;
grant select, insert on run_reminder to factory_app;
grant select, insert on mail_outbox to factory_app;
grant update (failed_attempts, due_at, sent_at, updated_at) on mail_outbox to factory_app;
grant select, insert on person_contact to factory_app;
grant update (email, updated_at, updated_by) on person_contact to factory_app;
-- A redone design replaces the run's project (PRD-011 FR-004); the starter and the design version
-- it was made from stay.
grant delete on run_scaffold to factory_app;
grant delete on scaffold_file to factory_app;
