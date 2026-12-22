#!/usr/bin/env python3
"""Check the schema conventions of a service's Flyway migrations (DEC-013 K11 Q8, Q9a, Q9b).

Reads every src/main/resources/db/migration/V*.sql of the services directory in version order and
replays the schema they build:

- names of tables, columns, constraints and indexes are lowercase snake_case;
- constraints and indexes use their prefix: pk_ (primary key), uk_ (unique), fk_ (foreign key),
  ck_ (check) and ix_ (index; uk_ for a unique index);
- every table has created_at and updated_at (timestamptz, not null) and, unless its table comment
  contains [system-managed], created_by and updated_by (not null);
- every table and column has a COMMENT ON (the data dictionary);
- migrations from a service's expand-only version on (config/sql/expand-only.json, DEC-013 K32 Q1) do
  not drop, rename, retype or tighten what the previous release uses: no DROP TABLE, DROP COLUMN,
  RENAME, ALTER COLUMN ... TYPE, SET NOT NULL, NOT NULL column without DEFAULT, or ADD CONSTRAINT
  on an existing table. One ADD CONSTRAINT is provably safe and passes: the same migration dropped
  a check constraint of the same name on the same table, both have the form `<column> in
  (<literals>)` on the same column, and the new one still allows every old value (a widening). A
  migration with `-- contract: <reason> (DEC-NNN)` is the second half of expand and contract and is
  exempt;
- a released migration never changes: every migration in the service's newest release tag
  (`<service>-v<version>`, which scripts/deliver-local.py creates) is still there with the same
  content. Flyway checksums cover the whole file, comments included, so an edited migration stops
  both the new and the previous release from starting. Without Git or a release tag there is
  nothing to compare.

Usage: python3 scripts/sql-conventions.py [services-directory]
Exit codes: 0 conventions met or nothing to check; 1 a convention is broken.
"""
import json
import os
import re
import subprocess
import sys
from pathlib import Path

NAME = re.compile(r"^[a-z][a-z0-9_]*$")
PREFIX = {"primary key": "pk_", "unique": "uk_", "foreign key": "fk_", "check": "ck_"}
AUDIT_TIMES = ("created_at", "updated_at")
AUDIT_ACTORS = ("created_by", "updated_by")
SYSTEM_MANAGED = "[system-managed]"
VERSION = re.compile(r"^V(\d+(?:[._]\d+)*)__.+\.sql$")
EXPAND_ONLY = Path(os.environ.get("KBI_SQL_EXPAND_ONLY") or
                   Path(__file__).resolve().parents[1] / "config/sql/expand-only.json")
CONTRACT = re.compile(r"^--\s*contract:\s*\S.*\(DEC-\d{3}\)", re.M)
IN_LIST = re.compile(r"^check\s*\(\s*(\w+)\s+in\s*\((.*)\)\s*\)$", re.I | re.S)
LITERAL = re.compile(r"^'(?:[^']|'')*'$")


def allowed_values(definition):
    """The column and the literals of `check (<column> in ('A', 'B', ...))`; None for any other check."""
    match = IN_LIST.match(definition.strip())
    if not match:
        return None
    values = split_top_level(match.group(2))
    if not values or not all(LITERAL.match(value) for value in values):
        return None
    return match.group(1).lower(), set(values)


def widens(old, table, definition):
    """Whether a check constraint replaces the dropped `old` (table, definition) and allows every old value."""
    if old is None or old[0] != table:
        return False
    before, after = allowed_values(old[1]), allowed_values(definition)
    return before is not None and after is not None and before[0] == after[0] and before[1] <= after[1]


def expand_only_errors(statement, tables_before, where, schema):
    """What in one statement breaks the previous release (DEC-013 K32 Q1)."""
    lower = statement.lower()
    if re.match(r"drop table\b", lower):
        return [f"{where}: DROP TABLE breaks the previous release; expand first, contract later (DEC-013 K32)"]
    match = re.match(r"alter table (?:only )?(?:if exists )?([\w\"]+) (.*)$", statement, re.I)
    if not match:
        return [f"{where}: RENAME breaks the previous release (DEC-013 K32)"] if re.search(r"\brename\b", lower) else []
    table, errors = match.group(1).strip('"').lower(), []
    dropped = dict(schema.dropped)
    for original in split_top_level(match.group(2)):
        action = original.lower()
        if m := re.match(r"drop constraint (?:if exists )?(\w+)", action):
            if m.group(1) in schema.constraints:
                dropped[m.group(1)] = schema.constraints[m.group(1)]
            continue
        if re.match(r"drop column\b", action):
            errors.append(f"{where}: DROP COLUMN on {table} breaks the previous release (DEC-013 K32)")
        elif re.match(r"rename\b", action):
            errors.append(f"{where}: RENAME on {table} breaks the previous release (DEC-013 K32)")
        elif re.match(r"alter column \S+ (set data )?type\b", action):
            errors.append(f"{where}: changing a column type on {table} breaks the previous release (DEC-013 K32)")
        elif re.match(r"alter column \S+ set not null\b", action):
            errors.append(f"{where}: SET NOT NULL on {table} breaks the previous release's writes (DEC-013 K32)")
        elif re.match(r"add column\b", action) and "not null" in action and " default " not in f" {action} ":
            errors.append(f"{where}: a NOT NULL column without DEFAULT on {table} breaks the previous release's "
                          "writes (DEC-013 K32)")
        elif re.match(r"add constraint\b", action) and table in tables_before:
            _, _, name, definition = original.split(" ", 3)
            if not widens(dropped.get(name.lower()), table, definition):
                errors.append(f"{where}: a new constraint on the existing table {table} can reject the previous "
                              "release's writes (DEC-013 K32); only replacing a dropped check constraint "
                              "`<column> in (...)` by one of the same name that allows every old value passes")
    return errors


def statements(text):
    """SQL statements without comments, split on semicolons outside string literals."""
    text = re.sub(r"--[^\n]*", " ", text)
    text = re.sub(r"/\*.*?\*/", " ", text, flags=re.S)
    parts, current, quoted = [], [], False
    for char in text:
        if char == "'":
            quoted = not quoted
        if char == ";" and not quoted:
            parts.append("".join(current).strip())
            current = []
        else:
            current.append(char)
    if "".join(current).strip():
        parts.append("".join(current).strip())
    return [" ".join(p.split()) for p in parts if p]


def split_top_level(body):
    """Comma-separated items of a parenthesized list, ignoring commas inside parentheses."""
    items, depth, current = [], 0, []
    for char in body:
        if char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
        if char == "," and depth == 0:
            items.append("".join(current).strip())
            current = []
        else:
            current.append(char)
    if "".join(current).strip():
        items.append("".join(current).strip())
    return items


class Schema:
    def __init__(self):
        self.tables = {}     # table -> {column: {"type": str, "not_null": bool}}
        self.comments = {}   # table or table.column -> text
        self.constraints = {}  # constraint -> (table, definition)
        self.dropped = {}    # constraints the current migration dropped: constraint -> (table, definition)
        self.errors = []

    def begin(self):
        """A new migration: constraints dropped by an earlier one no longer count as replaced."""
        self.dropped = {}

    def name(self, kind, name, where):
        if not NAME.match(name):
            self.errors.append(f"{where}: {kind} {name!r} is not lowercase snake_case")

    def constraint(self, table, name, definition, where):
        self.name("constraint", name, where)
        self.constraints[name.lower()] = (table.lower(), definition)
        for kind, prefix in PREFIX.items():
            if definition.lower().startswith(kind):
                if not name.startswith(prefix):
                    self.errors.append(f"{where}: {kind} constraint {name!r} must start with {prefix}")
                return

    def column(self, table, definition, where):
        words = definition.split()
        column = words[0].strip('"')
        self.name("column", column, where)
        self.tables[table][column] = {"type": words[1].lower() if len(words) > 1 else "",
                                      "not_null": "not null" in definition.lower()}

    def apply(self, statement, where):
        lower = statement.lower()
        if match := re.match(r"create table (?:if not exists )?([\w\"]+) \((.*)\)$", statement, re.I):
            table = match.group(1).strip('"')
            self.name("table", table, where)
            self.tables[table] = {}
            for item in split_top_level(match.group(2)):
                if item.lower().startswith("constraint "):
                    _, name, definition = item.split(" ", 2)
                    self.constraint(table, name, definition, where)
                elif not item.lower().startswith(("primary key", "unique", "foreign key", "check")):
                    self.column(table, item, where)
                else:
                    self.errors.append(f"{where}: unnamed constraint in table {table!r}; name it with its prefix")
        elif match := re.match(r"alter table (?:only )?([\w\"]+) (.*)$", statement, re.I):
            table = match.group(1).strip('"')
            columns = self.tables.setdefault(table, {})
            for action in split_top_level(match.group(2)):
                lowered = action.lower()
                if lowered.startswith("add column "):
                    self.column(table, action[len("add column "):].strip(), where)
                elif lowered.startswith("add constraint "):
                    _, _, name, definition = action.split(" ", 3)
                    self.constraint(table, name, definition, where)
                elif m := re.match(r"drop constraint (?:if exists )?(\w+)", lowered):
                    if m.group(1) in self.constraints:
                        self.dropped[m.group(1)] = self.constraints.pop(m.group(1))
                elif m := re.match(r"alter column (\w+) set not null", lowered):
                    columns.setdefault(m.group(1), {"type": "", "not_null": False})["not_null"] = True
                elif m := re.match(r"drop column (?:if exists )?(\w+)", lowered):
                    columns.pop(m.group(1), None)
                elif m := re.match(r"rename column (\w+) to (\w+)", lowered):
                    self.name("column", m.group(2), where)
                    columns[m.group(2)] = columns.pop(m.group(1), {"type": "", "not_null": False})
        elif match := re.match(r"create (unique )?index (?:concurrently )?(?:if not exists )?(\w+) on", lower):
            name, prefix = match.group(2), "uk_" if match.group(1) else "ix_"
            self.name("index", name, where)
            if not name.startswith(prefix):
                self.errors.append(f"{where}: index {name!r} must start with {prefix}")
        elif match := re.match(r"comment on table (\w+) is '(.*)'$", statement, re.I | re.S):
            self.comments[match.group(1)] = match.group(2)
        elif match := re.match(r"comment on column (\w+)\.(\w+) is '(.*)'$", statement, re.I | re.S):
            self.comments[f"{match.group(1)}.{match.group(2)}"] = match.group(3)
        elif match := re.match(r"drop table (?:if exists )?(\w+)", lower):
            self.tables.pop(match.group(1), None)

    def final_errors(self, where):
        errors = list(self.errors)
        for table, columns in sorted(self.tables.items()):
            if not self.comments.get(table, "").strip():
                errors.append(f"{where}: table {table!r} has no COMMENT ON TABLE (data dictionary)")
            required = list(AUDIT_TIMES)
            if SYSTEM_MANAGED not in self.comments.get(table, ""):
                required += AUDIT_ACTORS
            for column in required:
                if column not in columns:
                    errors.append(f"{where}: table {table!r} needs the audit column {column}")
                elif not columns[column]["not_null"]:
                    errors.append(f"{where}: audit column {table}.{column} must be NOT NULL")
                elif column in AUDIT_TIMES and columns[column]["type"] and columns[column]["type"] != "timestamptz":
                    errors.append(f"{where}: audit column {table}.{column} must be timestamptz")
            for column in sorted(columns):
                if not self.comments.get(f"{table}.{column}", "").strip():
                    errors.append(f"{where}: column {table}.{column} has no COMMENT ON COLUMN (data dictionary)")
        return errors


def version_key(path):
    return tuple(int(p) for p in re.split(r"[._]", VERSION.match(path.name).group(1)))


def expand_only_from(service):
    try:
        return json.loads(EXPAND_ONLY.read_text(encoding="utf-8"))["services"].get(service)
    except (OSError, ValueError, KeyError):
        return None


def git(directory, *args):
    result = subprocess.run(["git", "-C", str(directory), *args], capture_output=True, text=True)
    return result.stdout if result.returncode == 0 else None


def newest_release(directory):
    """The service's newest `<service>-v<major>.<minor>.<patch>` tag, if any."""
    pattern = re.compile(rf"^{re.escape(directory.name)}-v(\d+)\.(\d+)\.(\d+)$")
    tags = [(tuple(int(p) for p in match.groups()), tag)
            for tag in (git(directory, "tag", "--list", f"{directory.name}-v*") or "").split()
            if (match := pattern.match(tag))]
    return max(tags)[1] if tags else None


def released_errors(directory):
    """Migrations of the newest release that changed or disappeared since (Flyway checksums)."""
    tag = newest_release(directory)
    if tag is None:
        return []
    errors = []
    # Run in the service directory, ls-tree lists paths relative to it.
    for line in (git(directory, "ls-tree", "-r", tag, "--", ".") or "").splitlines():
        blob, relative = line.split()[2], Path(line.split("\t", 1)[1])
        if "target" in relative.parts or not relative.parent.as_posix().endswith("src/main/resources/db/migration") \
                or not VERSION.match(relative.name):
            continue
        current = directory / relative
        where = f"{directory.name}/{relative.as_posix()}"
        if not current.is_file():
            errors.append(f"{where}: released in {tag} and since removed; a released migration never "
                          "changes (Flyway checksums)")
        elif (git(directory, "hash-object", "--", relative.as_posix()) or "").strip() != blob:
            errors.append(f"{where}: changed since it was released in {tag}; a released migration never "
                          "changes, not even a comment (Flyway checksums). Restore it and fix in a new migration")
    return errors


def check_service(directory):
    migrations = sorted((p for p in directory.glob("**/src/main/resources/db/migration/V*.sql")
                         if VERSION.match(p.name) and "target" not in p.parts), key=version_key)
    if not migrations:
        return None
    schema, first = Schema(), expand_only_from(directory.name)
    expand_errors = []
    for migration in migrations:
        text = migration.read_text(encoding="utf-8")
        where = migration.relative_to(directory.parent).as_posix()
        checked = first is not None and version_key(migration)[0] >= first and not CONTRACT.search(text)
        tables_before = set(schema.tables)
        schema.begin()
        for statement in statements(text):
            if checked:
                expand_errors += expand_only_errors(statement, tables_before, where, schema)
            schema.apply(statement, where)
    return (released_errors(directory) + expand_errors
            + schema.final_errors(f"{directory.name} (after {migrations[-1].name})"))


def main(argv):
    root = Path(argv[1]) if len(argv) > 1 else Path(__file__).resolve().parents[1] / "services"
    errors, checked = [], 0
    for directory in sorted(p for p in root.iterdir() if p.is_dir()) if root.is_dir() else []:
        result = check_service(directory)
        if result is not None:
            checked += 1
            errors += result
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    print(f"SQL conventions met: {checked} service(s) with migrations" if checked
          else "SKIP: No Flyway migrations under services.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
