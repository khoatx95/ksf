# SQL migrations: SQLFluff and schema conventions

`./scripts/check-sql.sh [services-directory]` checks every
`src/main/resources/db/migration/*.sql` under `services/`
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q8 and Q9). Any
finding fails.

1. **SQLFluff 4.5.0** ([tools/python/sqlfluff.txt](../../tools/python/sqlfluff.txt)) lints each
   migration with [.sqlfluff](.sqlfluff): PostgreSQL dialect, lowercase keywords, identifiers,
   functions, literals and types, and lines of at most 120 characters. Its default rules apply,
   including `RF04`, which rejects keywords used as identifiers. `sqlfluff fix --config
   config/sql/.sqlfluff <file>` applies the layout fixes.
2. **[sql-conventions.py](../../scripts/sql-conventions.py)** replays a service's migrations in
   version order and checks the schema they build:
   - table, column, constraint and index names are lowercase snake_case;
   - constraints are named with `pk_` (primary key), `uk_` (unique), `fk_` (foreign key) or
     `ck_` (check); indexes with `ix_`, or `uk_` when unique; unnamed constraints fail;
   - every table has `created_at` and `updated_at` (`timestamptz`, `NOT NULL`, set by the
     application clock) and `created_by` and `updated_by` (`NOT NULL`, the actor's username or
     `system`). A table whose rows only the system changes is exempt from the actor columns
     when its `COMMENT ON TABLE` contains `[system-managed]`;
   - every table and column has a `COMMENT ON`: the comments are the data dictionary;
   - migrations from the service's version in [expand-only.json](expand-only.json) on are
     expand-only, so the previous release keeps working against the new schema
     ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K32 Q1): no
     `DROP TABLE`, `DROP COLUMN`, `RENAME`, column type change, `SET NOT NULL`, `NOT NULL`
     column without `DEFAULT`, or `ADD CONSTRAINT` on an existing table. Remove or rename in two
     releases: expand, release, then contract in a migration marked
     `-- contract: <reason> (DEC-NNN)`. A service is added to the file with its first release.
     One new constraint on an existing table is provably safe and passes: a check constraint
     `<column> in ('A', 'B', ...)` that replaces, in the same migration, a dropped check
     constraint of the same name on the same table and column, and still allows every old value.
     To allow a new value, drop the constraint and add it again, wider:

     ```sql
     alter table orders drop constraint ck_orders_state;
     alter table orders add constraint ck_orders_state
     check (state in ('OPEN', 'PAID', 'SHIPPED'));
     ```

     Narrowing, another column, another name, a literal in another case, an expression, or a
     constraint dropped by an earlier migration still fails;
   - a released migration never changes, not even a comment: Flyway's checksums cover the whole
     file, so an edited migration stops both the new and the previous release from starting. Every
     migration in the service's newest release tag (`<service>-v<version>`, created by
     `scripts/deliver-local.py`, newest by version) must still exist with the same Git blob.

```sh
./scripts/check-sql.sh
python3 scripts/test-sql.py   # skip, compliant migrations, and each kind of finding
```

Limits:

- The convention check understands the statements the services use: `create table`,
  `alter table ... add column | add constraint | drop constraint | alter column ... set not null |
  drop column | rename column`, `create [unique] index`, `comment on`. Other DDL is ignored, so review it.
- A released migration must not change; fix a finding in a new migration.
- The release-tag comparison needs the tags. Delivery creates them in the local repository and
  pushes nothing, so CI compares only once the tags are pushed (`git push origin <tag>`); the
  hooks compare on the machine that delivers. Without Git or a tag the service is not compared.
- Only the `<column> in (<literals>)` form of a check constraint is compared. Any other
  replacement, such as a wider range or a changed expression, counts as a new constraint on an
  existing table; such a migration needs `-- contract: <reason> (DEC-NNN)` and the previous
  release's run against the new schema at delivery (DEC-013 K32 Q2) shows it is safe.
- The values must be plain quoted literals: `'A'::text` or `upper('a')` is an expression, so a
  constraint with one is not compared and fails.
