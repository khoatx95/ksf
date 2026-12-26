#!/usr/bin/env python3
"""Verify scripts/check-sql.sh against temporary services (paths with spaces on purpose): an explicit
skip, compliant migrations across versions, SQLFluff findings, naming and prefix violations, missing
audit columns, nullable audit columns, the system-managed exemption, missing comments
(DEC-013 K11 Q8, Q9), expand-only migrations (K32 Q1) with widened check constraints, and released migrations that changed since
the service's newest release tag."""
import os
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]

V1 = """-- Orders.
create table orders (
    id uuid not null,
    total numeric(12, 2) not null,
    created_at timestamptz not null,
    created_by varchar(64) not null,
    updated_at timestamptz not null,
    updated_by varchar(64) not null,
    constraint pk_orders primary key (id),
    constraint ck_orders_total check (total >= 0)
);

create index ix_orders_created_at on orders (created_at);
"""
V2 = """alter table orders
add column customer varchar(64);

comment on table orders is 'Placed orders.';
comment on column orders.id is 'Identifier.';
comment on column orders.total is 'Order total.';
comment on column orders.customer is 'Customer reference.';
comment on column orders.created_at is 'Creation time.';
comment on column orders.created_by is 'Creator.';
comment on column orders.updated_at is 'Last change.';
comment on column orders.updated_by is 'Last changer.';
"""
SYSTEM = """create table outbox (
    id uuid not null,
    checked_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    constraint pk_outbox primary key (id)
);

comment on table outbox is 'Events waiting for publication. [system-managed]';
comment on column outbox.id is 'Identifier.';
comment on column outbox.checked_at is 'A name that begins like a check constraint.';
comment on column outbox.created_at is 'Creation time.';
comment on column outbox.updated_at is 'Last change.';
"""


def write(root, files):
    for name, content in files.items():
        path = root / "orders/src/main/resources/db/migration" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
    return root


def check(root, expected_status, expected=(), env=None):
    result = subprocess.run([str(REPO / "scripts/check-sql.sh"), str(root)], text=True, capture_output=True,
                            env={**os.environ, **(env or {})})
    output = result.stdout + result.stderr
    if result.returncode != expected_status or any(text not in output for text in expected):
        raise AssertionError(f"Expected {expected_status} with {expected}, got {result.returncode}:\n{output}")


with tempfile.TemporaryDirectory(prefix="kbi sql ") as temporary:
    base = Path(temporary)
    (base / "empty").mkdir()
    check(base / "empty", 0, ("SKIP:",))

    check(write(base / "compliant", {"V1__orders.sql": V1, "V2__customer.sql": V2,
                                     "V3__outbox.sql": SYSTEM}), 0, ("SQL conventions met",))

    check(write(base / "style", {"V1__orders.sql": V1.replace("create table", "CREATE TABLE"),
                                 "V2__customer.sql": V2}), 1, ("CP01",))

    check(write(base / "naming", {
        "V1__orders.sql": V1.replace("pk_orders", "orders_pkey").replace("ix_orders_created_at", "orders_created_idx")
                            .replace("total numeric", "orderTotal numeric").replace("(total >= 0)", "(orderTotal >= 0)"),
        "V2__customer.sql": V2.replace("orders.total", "orders.orderTotal")}), 1,
        ("primary key constraint 'orders_pkey' must start with pk_", "index 'orders_created_idx' must start with ix_",
         "column 'orderTotal' is not lowercase snake_case"))

    check(write(base / "audit", {
        "V1__orders.sql": V1.replace("    created_by varchar(64) not null,\n", "")
                            .replace("updated_by varchar(64) not null", "updated_by varchar(64)"),
        "V2__customer.sql": V2.replace("comment on column orders.created_by is 'Creator.';\n", "")}), 1,
        ("table 'orders' needs the audit column created_by", "audit column orders.updated_by must be NOT NULL"))

    check(write(base / "comments", {"V1__orders.sql": V1, "V2__customer.sql": V2.replace(
        "comment on column orders.customer is 'Customer reference.';\n", "")}), 1,
        ("column orders.customer has no COMMENT ON COLUMN",))

    check(write(base / "uncommented", {"V1__orders.sql": V1}), 1, ("table 'orders' has no COMMENT ON TABLE",))

    target = write(base / "target-ignored", {"V1__orders.sql": V1, "V2__customer.sql": V2})
    stale = target / "orders/target/classes/db/migration/V9__bad.sql"
    stale.parent.mkdir(parents=True)
    stale.write_text("CREATE TABLE Bad (x int);\n", encoding="utf-8")
    check(target, 0, ("SQL conventions met",))

    # Expand-only migrations from a service's configured version on (DEC-013 K32 Q1).
    config = base / "expand-only.json"
    config.write_text('{"services": {"orders": 3}}', encoding="utf-8")
    expand = {"KBI_SQL_EXPAND_ONLY": str(config)}
    additive = """alter table orders
add column note varchar(200),
add column status varchar(16) default 'open' not null;

comment on column orders.note is 'Free text.';
comment on column orders.status is 'Order status.';
"""
    check(write(base / "expand-additive", {"V1__orders.sql": V1, "V2__customer.sql": V2, "V3__note.sql": additive}),
          0, ("SQL conventions met",), expand)
    destructive = {
        "alter table orders drop column customer;\n": "DROP COLUMN on orders",
        "alter table orders rename column customer to buyer;\ncomment on column orders.buyer is 'Buyer.';\n": "RENAME on orders",
        "alter table orders alter column customer type varchar(32);\n": "changing a column type on orders",
        "alter table orders alter column customer set not null;\n": "SET NOT NULL on orders",
        "alter table orders add column region varchar(8) not null;\ncomment on column orders.region is 'Region.';\n":
            "a NOT NULL column without DEFAULT on orders",
        "alter table orders add constraint uk_orders_customer unique (customer);\n":
            "a new constraint on the existing table orders",
        "drop table orders;\n": "DROP TABLE breaks the previous release",
    }
    for number, (statement, message) in enumerate(destructive.items()):
        check(write(base / f"expand-{number}", {"V1__orders.sql": V1, "V2__customer.sql": V2, "V3__change.sql": statement}),
              1, (message,), expand)
    contract = "-- contract: customer moved to the customers service in 2.0 (DEC-999)\nalter table orders drop column customer;\n"
    check(write(base / "expand-contract", {"V1__orders.sql": V1, "V2__customer.sql": V2, "V3__contract.sql": contract}),
          0, ("SQL conventions met",), expand)
    # Replacing a check constraint `<column> in (...)` with a wider one of the same name is provably safe.
    statuses = V1.replace("total numeric(12, 2) not null,", "total numeric(12, 2) not null,\n    state varchar(16) not null,") \
        .replace("    constraint ck_orders_total", "    constraint ck_orders_state check (state in ('OPEN', 'PAID')),\n"
                 "    constraint ck_orders_total")
    statuses_v2 = V2 + "comment on column orders.state is 'Order state.';\n"

    def replaced(definition, name="ck_orders_state", table="orders"):
        return f"alter table {table} drop constraint ck_orders_state;\nalter table {table} add constraint {name}\n{definition};\n"
    widening = {
        "wider": (replaced("check (state in ('OPEN', 'PAID', 'SHIPPED'))"), 0, "SQL conventions met"),
        "one-statement": ("alter table orders drop constraint ck_orders_state,\nadd constraint ck_orders_state check "
                          "(state in ('PAID', 'SHIPPED', 'OPEN'));\n", 0, "SQL conventions met"),
        "narrower": (replaced("check (state in ('OPEN'))"), 1, "a new constraint on the existing table orders"),
        "other-case": (replaced("check (state in ('open', 'PAID', 'SHIPPED'))"), 1, "a new constraint on the existing table"),
        "other-column": (replaced("check (customer in ('OPEN', 'PAID', 'SHIPPED'))"), 1, "a new constraint on the existing table"),
        "not-a-list": (replaced("check (state <> '')"), 1, "a new constraint on the existing table"),
        "expression": (replaced("check (state in ('OPEN', 'PAID', upper(customer)))"), 1, "a new constraint on the existing table"),
        "other-name": (replaced("check (state in ('OPEN', 'PAID', 'SHIPPED'))", name="ck_orders_state_v2"), 1,
                       "a new constraint on the existing table"),
        "not-dropped": ("alter table orders add constraint ck_orders_state_more check (state in ('OPEN', 'PAID', 'SHIPPED'));\n",
                        1, "a new constraint on the existing table"),
    }
    for name, (migration, status, message) in widening.items():
        check(write(base / f"widen-{name}", {"V1__orders.sql": statuses, "V2__customer.sql": statuses_v2,
                                             "V3__state.sql": migration}), status, (message,), expand)
    # A constraint dropped by an earlier migration is not replaced: rows written meanwhile may not fit.
    check(write(base / "widen-later", {"V1__orders.sql": statuses, "V2__customer.sql": statuses_v2
                                       + "alter table orders drop constraint ck_orders_state;\n",
                                       "V3__state.sql": "alter table orders add constraint ck_orders_state check "
                                                        "(state in ('OPEN', 'PAID', 'SHIPPED'));\n"}),
          1, ("a new constraint on the existing table orders",), expand)
    check(write(base / "expand-before", {"V1__orders.sql": V1, "V2__customer.sql": V2 + "alter table orders alter column customer set not null;\n"}),
          0, ("SQL conventions met",), expand)

    # A released migration never changes (Flyway checksums): compared with the newest release tag.
    released = write(base / "released", {"V1__orders.sql": V1, "V2__customer.sql": V2})
    isolated = {**os.environ, "GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1"}

    def git(*args):
        subprocess.run(["git", "-C", str(released), "-c", "user.name=test", "-c", "user.email=test@example.test",
                        "-c", "commit.gpgsign=false", "-c", "core.hooksPath=" + os.devnull, *args],
                       check=True, capture_output=True, env=isolated)

    migrations = released / "orders/src/main/resources/db/migration"
    git("init", "-q")
    git("add", ".")
    git("commit", "-q", "-m", "orders 0.9.0")
    git("tag", "orders-v0.9.0")
    check(released, 0, ("SQL conventions met",))
    (migrations / "V3__outbox.sql").write_text(SYSTEM, encoding="utf-8")
    check(released, 0, ("SQL conventions met",))
    (migrations / "V2__customer.sql").write_text(V2.replace("'Customer reference.'", "'Customer.'"), encoding="utf-8")
    check(released, 1, ("V2__customer.sql: changed since it was released in orders-v0.9.0",))
    # The newest tag by version, not by name: 0.10.0 released the edited V2.
    git("add", ".")
    git("commit", "-q", "-m", "orders 0.10.0")
    git("tag", "orders-v0.10.0")
    check(released, 0, ("SQL conventions met",))
    (migrations / "V1__orders.sql").unlink()
    check(released, 1, ("V1__orders.sql: released in orders-v0.10.0 and since removed",))

print("SQL checks passed: explicit skip, compliant migrations across versions, a system-managed table, a SQLFluff "
      "finding, naming and prefix violations, missing and nullable audit columns, missing comments, and build "
      "output ignored, and expand-only migrations: additive changes pass, each destructive change fails, a widened check "
      "constraint passes and every other replacement fails, a contract migration and migrations before the configured version are exempt, and released migrations: new ones pass, an "
      "edited or removed one fails, compared with the newest release tag by version.")
