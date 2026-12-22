# DEC-022: Standards, starters and review gates for generated products

## What

Choices for [PRD-007](../../docs/prd/PRD-007-templates-and-scaffolding.md),
[PRD-008](../../docs/prd/PRD-008-code-submission.md) and
[PRD-010](../../docs/prd/PRD-010-automated-review.md).

- Status: decided
- Conflict / relationship IDs: none (scope and threshold choices)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

The standards of generated products, the approval of starters, the naming of rules in tests, the
blocking findings and the meaning of a weak test were open.

## Where

The starters, the build sandbox, the review step and the CI of generated products.

## When

From PRD-007. Revisit the thresholds when real runs show how often they return code to the agent.

## How

### Recommendation and question

- **Q1. Standards of generated products:** a smaller set owned by the starter (recommended), or the
  full set of this repository.
- **Q2. Starter approval:** the operator through a pull request (recommended), a platform role, or two
  operators.
- **Q3. Rule in a test:** JUnit `@Tag` (recommended), a custom annotation, or a method prefix.
- **Q4. Blocking findings:** secrets and High or Critical (recommended), every finding, or secrets.
- **Q5. Weak test:** no assertion (recommended), mutation score, or both.
- **Q6. Checks that need Docker or a network:** the project's CI (recommended), a more open sandbox,
  or leave them out.
- **Q7. Mutation score below which a rule is weak:** 60% and informing (recommended), 80% and
  informing, or 60% and blocking.
- **Q8. A rule with no test:** blocks (recommended), or is only listed.

### User decision

The user instructed on 2026-12-22: "Ask me to answer open question for prd 004-014 including from
prd 002 then approve all of them". The answers given in that conversation:

- **Q1: the full set of this repository.** Not the recommended smaller set. It means the standards and
  checks that apply to a service's code and build.
- **Q2: the operator, through a pull request and a release.**
- **Q3: `@Tag("BR-001")`.**
- **Q4: any secret and any High or Critical security finding.**
- **Q5: mutation score.** Not the recommended missing assertion.
- **Q6: they run in the generated project's CI.**
- **Q7: below 60%, blocking.**
- **Q8: a rule with no test blocks too.**

Condition: PIT and its JUnit plugin have no official statement of support for JUnit 6. Prove them on
the starter first; if they do not work, ask the user again instead of dropping the gate.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Full set | One level of quality | More failures for the agent to fix; slower builds | PRD-007 FR-006 |
| Q2 Pull request | No new role or screen | A new starter needs a release | PRD-007 FR-001 |
| Q3 `@Tag` | Standard JUnit | A free-text number can be mistyped | PRD-008 FR-006 |
| Q4 Secrets and High | Blocks real risk | Lower findings reach the approver | PRD-010 FR-002 |
| Q6 Project CI | The sandbox stays closed | Those failures appear only after publishing | PRD-009 NFR-002 |
| Q7, Q8 Blocking mutation score | Tests have to catch faults | Slower review, against PRD-010 NFR-001; runs can pause on a hard rule | PRD-010 FR-002, FR-003 |

## Anti-patterns

- Lowering the threshold or removing a tag to let a run pass.
- Giving the sandbox a network route to run a check that belongs in CI.
- Putting a deployment secret in pull request checks. An analysis token in that CI is readable by
  code the agent wrote: give it no other right.

## Verification

PRD-007, PRD-008 and PRD-010 record the choices. Their implementations test a seeded secret, a rule
without a test, a rule whose tests assert nothing and the 10-minute review limit.
