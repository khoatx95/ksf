# AI Software Factory milestones

The user's AI agent does the thinking; the factory guides, builds and checks. This roadmap splits the
[architecture diagram](ai-software-factory.png) into 14 milestones, each with its own PRD. Every
milestone ends in something that can be demonstrated using only it and the milestones it depends on.

Each PRD's frontmatter gives its status. Numeric limits are proposals unless a requirement cites a decision.

## Milestones

| Phase | PRD | Milestone | Depends on | Demonstrates |
|---|---|---|---|---|
| A. Control plane | [PRD-001](PRD-001-access-and-projects.md) | Identity, projects and audit foundation | none | Isolated projects with an audit trail |
| A. Control plane | [PRD-002](PRD-002-versioned-specs-and-storage.md) | Versioned specs and artifact storage | 001 | Inputs stored as immutable versions |
| A. Control plane | [PRD-003](PRD-003-run-orchestrator-and-job-queue.md) | Run orchestrator and job queue | 001, 002 | Stub run survives a crash and can be stopped |
| B. Agent designs | [PRD-004](PRD-004-mcp-server-and-agent-claims.md) | MCP server, agent tokens and claims | 003 | A real agent claims a task over MCP |
| B. Agent designs | [PRD-005](PRD-005-requirements-and-design-stages.md) | Requirements analysis and design submissions | 004 | Agent produces a validated spec and design |
| B. Agent designs | [PRD-006](PRD-006-console-and-design-approval.md) | Web console and design approval | 005 | Person approves a design with a passkey |
| C. Agent builds | [PRD-007](PRD-007-templates-and-scaffolding.md) | Template library and project scaffolding | 006 | Approved design becomes a compiling project |
| C. Agent builds | [PRD-008](PRD-008-code-submission.md) | Code submission | 007 | Agent's code stored as an exact version |
| C. Agent builds | [PRD-009](PRD-009-build-sandbox.md) | Build sandbox, tests and reports | 008 | Code built and tested in a sandbox |
| C. Agent builds | [PRD-010](PRD-010-automated-review.md) | Automated review | 009 | Unsafe code and test gaps surfaced |
| D. Ship | [PRD-011](PRD-011-code-approval-and-pauses.md) | Code approval, pauses and reminders | 010 | Code approved; paused runs resolved |
| D. Ship | [PRD-012](PRD-012-publish-pull-request.md) | Publish a pull request | 011 | First input-to-pull-request run |
| E. Close the loop | [PRD-013](PRD-013-webhooks-ci-results-and-cli.md) | Git webhooks, CI results and CLI | 012 | Merge and CI results close the run |
| E. Close the loop | [PRD-014](PRD-014-existing-projects-and-returns.md) | Existing projects and returns to the latest main | 013 | Second feature on an existing product |

## Order of work

```mermaid
flowchart LR
  A["001-003 Control plane"] --> B["004-006 Agent designs"]
  B --> C["007-010 Agent builds"]
  C --> D["011-012 Ship"]
  D --> E["013-014 Close the loop"]
```

The order is mostly linear. The starter templates (007) and the sandbox runner (009) can be built early
against hand-written fixtures.

The first point with user value is PRD-006: an approved spec, API contract and schema. PRD-012 is the
first complete run for a new product.

## Diagram coverage

| Diagram element | PRD |
|---|---|
| Web console: submit, stop, what changed | 006 |
| Web console: reminders | 011 |
| CLI and Git webhooks | 013 |
| Access control, single sign-on, roles, isolation | 001 |
| Webhook signatures | 013 |
| Pipeline orchestrator, run limits | 003 |
| Merged or closed pull request ends the run | 013 |
| Projects and versioned specs | 001, 002 |
| Current spec is the one in `main` | 014 |
| Approvals, fresh passkey, second approver | 006, 011 |
| Append-only audit trail | 001 |
| Job queue | 003 |
| PostgreSQL, object storage, backups | 002 |
| MCP server, resources, project tokens | 004 |
| Agent claims | 004 |
| 1 Analyze requirements and 2 Design | 005 |
| Human approval: design | 006 |
| 3 Scaffold project, template library | 007 |
| Scaffold from latest `main`, reapply, mark conflicts | 014 |
| 4 Generate code, `submit_code`, late work | 008 |
| 5 Build and test, build sandbox, reports | 009 |
| 6 Review | 010 |
| Pause for a person | 003, 011 |
| Human approval: code | 011 |
| 7 Publish | 012 |
| Generated product | 007, 014 |
| Your CI/CD feedback | 013 |

## Decisions

PRD-001 to PRD-014 are approved and have no open questions. Their choices are recorded in:

| PRDs | Decisions |
|---|---|
| 001 | [DEC-016](../../knowledge/decisions/DEC-016-factory-identity.md): the service is `factory`, with Keycloak as its identity provider |
| 002 | [DEC-017](../../knowledge/decisions/DEC-017-factory-object-storage-and-retention.md): object storage and retention; [DEC-018](../../knowledge/decisions/DEC-018-factory-malware-scanning.md): no malware scanning until artifacts are served |
| 003 | [DEC-019](../../knowledge/decisions/DEC-019-factory-run-limits-and-transitions.md): run limits and transitions |
| 004 | [DEC-020](../../knowledge/decisions/DEC-020-factory-agent-access.md): Spring AI and agent authentication through Keycloak |
| 005, 006 | [DEC-021](../../knowledge/decisions/DEC-021-factory-design-review.md): React console and passkeys verified by the factory |
| 007, 008, 010 | [DEC-022](../../knowledge/decisions/DEC-022-factory-generated-code-rules.md): standards and review gates of generated products |
| 009 | [DEC-023](../../knowledge/decisions/DEC-023-factory-build-sandbox.md): hardened Docker sandbox and library mirror |
| 011 to 014 | [DEC-024](../../knowledge/decisions/DEC-024-factory-shipping-and-returns.md): GitHub, email reminders, CLI and returns |
