# API and event contracts: Spectral, openapi-diff and @asyncapi/diff

`./scripts/check-api.sh [services-directory]` verifies contracts placed under
`services/<name>/api/`. A YAML or JSON file there counts as a contract only when it has
a top-level `openapi:` key (an OpenAPI document) or `asyncapi:` key (an AsyncAPI event
contract,
[DEC-003](../../knowledge/decisions/DEC-003-architecture-fitness-functions.md)).

1. **Spectral 6.17.1** with [ruleset.yaml](ruleset.yaml). Errors fail; warnings are
   reported. The ruleset combines:
   - Spectral's recommended OpenAPI rules;
   - Spectral's recommended AsyncAPI rules (`spectral:asyncapi`, AsyncAPI 2.x and
     3.0), for event contracts;
   - `kbi-problem-details`: error responses (4xx/5xx) that have a body must offer
     `application/problem+json`. This is the RFC 9457 requirement in the
     [API standards](../../knowledge/standards/03-api-standards.md).
   - `kbi-timestamp-format`: properties named `*At`, `*Time` or `timestamp` are
     `type: string` with `format: date-time` (RFC 3339)
     ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q10).
   - `kbi-pagination` ([functions/kbi-pagination.js](functions/kbi-pagination.js)): a GET whose
     200 response is a collection (an array, or an object with an `items` array) declares a
     `limit` query parameter with a `maximum` of at most 100, and a `cursor`, unless it
     declares `x-pagination: offset` with an `x-pagination-reason` and an `offset` parameter
     (DEC-013 K11 Q11).
   - `kbi-idempotency` ([functions/kbi-idempotency.js](functions/kbi-idempotency.js)): every
     POST declares `x-idempotency` (`natural-key`, `idempotency-key` with an `Idempotency-Key`
     header parameter, or `repeatable`) and an `x-idempotency-reason` (DEC-013 K11 Q13a).
2. **openapi-diff 2.1.7** compares each OpenAPI document with its base version and
   writes a Markdown change log to `build/reports/api/`. **@asyncapi/diff 0.6.1**
   ([tools/asyncapi-diff](../../tools/asyncapi-diff/diff.cjs)) does the same for
   AsyncAPI documents, and **graphql 17.1.0**
   ([tools/graphql-diff](../../tools/graphql-diff/diff.cjs)) for GraphQL schemas, the files
   `services/<name>/api/*.graphqls`. It writes the classified changes as JSON, after resolving local
   `$ref`s, and rejects external ones. Base versions come from:
   - the Git ref in `API_BASE_REF` (default `origin/main`; CI uses the pull
     request's base branch); or
   - the directory in `API_BASE_DIR`.

   A Git ref that cannot be resolved is an error.

   **Compatibility gate**
   ([DEC-002](../../knowledge/decisions/DEC-002-vulnerability-and-api-compatibility-gates.md),
   `scripts/api-compatibility.py`):

   - An incompatible change to an existing document fails.
   - A contract that exists in the base but not any more fails. This covers a removal
     and a rename, and applies even when no contract remains.
   - A document that is not in the base is new and is not compared.
   - A document that changes from OpenAPI to AsyncAPI, or back, is a breaking change.
   - AsyncAPI changes that @asyncapi/diff classifies as breaking fail. Examples are
     channel addresses, removed channels, operations or messages, operation actions,
     and content types.
   - GraphQL changes that graphql-js classifies as breaking fail, such as a removed field, type
     or argument. Its "dangerous" changes are listed and do not fail.
   - Changes that @asyncapi/diff leaves unclassified are listed as `UNCLASSIFIED` and do not fail. These
     include every payload schema change: a removed property, a changed type, a new
     required field. Review them for consumers. Tested with @asyncapi/diff 0.6.1 on
     2026-12-02; see DEC-003.

```sh
./scripts/check-api.sh
python3 scripts/test-api.py
```

## Breaking changes

A deliberate breaking change ships as a new major version: add a new document (for
example `openapi-v2.yaml` or `events-v2.yaml`, with `info.version` 2.0.0) next to the
existing one, and keep the old one unchanged while consumers migrate.

Changing or removing an existing contract incompatibly needs the user's approval
through the [decision process](../../knowledge/decisions/README.md). Then:

1. Add an entry to [breaking-changes.json](breaking-changes.json):

   | Field | Value |
   |---|---|
   | `document` | Path relative to `services/` (for example `orders/api/openapi.yaml`) |
   | `baseSha256` | SHA-256 of the base version's bytes |
   | `sha256` | SHA-256 of the new version's bytes, or `null` for a removal |
   | `decision` | A `knowledge/decisions/DEC-NNN-*.md` record with `- Status: decided` |

   A failing check prints both hashes.

2. Put the identical JSON object in a fenced `api-breaking-change` block in that
   decision record.

The approval covers exactly that base and that new revision; any further edit needs a
new one. It stays visible as `APPROVED <decision>`. After the change is merged, the
entry matches nothing and is reported as `UNUSED`; remove it.

Spectral and @asyncapi/diff are installed with `npm ci` from
[tools/spectral](../../tools/spectral) and [tools/asyncapi-diff](../../tools/asyncapi-diff).
The lockfiles pin every package by its integrity hash. They need Node.js 20 or later.

Limits: a valid, compatible contract says nothing about whether the implementation
matches it. That needs contract tests in the service.
