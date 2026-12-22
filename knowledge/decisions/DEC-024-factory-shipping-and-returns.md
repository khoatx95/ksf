# DEC-024: Pauses, publishing, events and existing projects of the factory

## What

Choices for [PRD-011](../../docs/prd/PRD-011-code-approval-and-pauses.md) to
[PRD-014](../../docs/prd/PRD-014-existing-projects-and-returns.md).

- Status: decided
- Conflict / relationship IDs: none (product and technology choices)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

Who clears an alarm, how reminders are sent, the Git host and client, automatic runs, the CLI, when
`main` no longer fits a design and whether repositories are imported were open.

## Where

`services/factory`, its CLI and its GitHub integration.

## When

From PRD-011. Revisit the Git host when another one is wanted, and the pause rule of PRD-014 when it
pauses runs that would have applied cleanly too often.

## How

### Recommendation and question

- **Q1. Clearing a false alarm:** an approver who may also approve (recommended), an approver who then
  may not, or an administrator.
- **Q2. Reminders:** console (recommended), with email, or with chat.
- **Q3. Git host:** GitHub (recommended), with GitLab, or with Forgejo.
- **Q4. Git client:** the host REST API (recommended), JGit, or the `git` command.
- **Q5. Automatic runs:** none (recommended), on a spec change, or from a labeled issue.
- **Q6. CLI:** Java (recommended), Go, or Python.
- **Q7. `main` no longer fits:** an incompatible change to what the design touches (recommended), any
  change to the contract or migrations, or only a failed build.
- **Q8. Importing repositories:** not planned (recommended), or a new milestone.

### User decision

The user instructed on 2026-12-22: "Ask me to answer open question for prd 004-014 including from
prd 002 then approve all of them". The answers given in that conversation:

- **Q1: an approver, who may also approve.**
- **Q2: console and email.** Not the recommended console only. A failed email is retried from a
  transactional outbox; SMTP timeouts follow
  [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K4.
- **Q3: GitHub**, through a GitHub App limited to the project's repository.
- **Q4: the GitHub REST API**, with no new dependency.
- **Q5: none.**
- **Q6: Java, released as a runnable jar.**
- **Q7: any change to the contract or the migrations on `main` since approval.** Not the recommended
  check of what the design touches.
- **Q8: not planned.**

Consequence of Q7: where it meets PRD-012 FR-002, which returns a run with conflicting migration
order to step 3, the later and stricter rule of PRD-014 applies: a change of migrations on `main`
pauses the run.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Approver, both | Works for one person | The same person dismisses a risk and accepts the code | PRD-011 FR-005 |
| Q2 Email | People are told outside the console | An SMTP server, an outbox and failure tests | PRD-011 FR-006, FR-007 |
| Q4 REST API | No new dependency; distroless image unchanged | Tied to GitHub | PRD-012 FR-001 |
| Q5 None | No loops; no untrusted text starts work | A person starts each run | PRD-013 FR-006 |
| Q7 Any change | Simple and predictable | Pauses runs that would have applied cleanly | PRD-014 FR-003 |

## Anti-patterns

- Changing run state because an email failed.
- Giving the GitHub App access to repositories other than the project's.
- Starting a run from a webhook.

## Verification

PRD-011 to PRD-014 record the choices and their acceptance criteria.
