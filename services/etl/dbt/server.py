"""Builds the marts of the warehouse when the service etl asks for it (PRD-022 FR-003, FR-004).

POST /builds with the password runs "dbt build", which makes each mart beside the published one and
tests it. A mart whose own tests and inputs are right then takes the place of the published one; the
others stay as they are. The answer tells which is which. The body
can name datasets that are "held" (PRD-023 FR-002): the marts that read their events are not built. GET /health answers once the server listens.

"python3 server.py --health" is the health check of the container.
"""
import hmac
import json
import os
import re
import subprocess
import sys
import threading
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import psycopg2
from psycopg2 import errors, sql

PROJECT = Path(__file__).resolve().parent
NEXT, PUBLISHED = "marts_next", "marts"
# The service gives up after 30 minutes (NFR-002).
BUILD_SECONDS = 25 * 60
# A query of a reader takes at most a minute, and new ones should not wait for it behind the swap.
SWAP_ATTEMPTS, LOCK_MILLISECONDS, PAUSE_SECONDS = 40, 500, 2
DATASET, MAX_BYTES = re.compile(r"[a-z][a-z0-9-]{0,62}"), 65536


def setting(name):
    return os.environ[f"ETL_DBT_{name}"]


def target():
    return Path(os.environ.get("ETL_DBT_WORK_DIRECTORY", "/tmp")) / "target"


def staging(dataset):
    """The model that reads the events of a dataset."""
    return "stg_" + dataset.replace("-", "_")


def run_dbt(held):
    """Builds and tests what reads no held dataset; a failed test is an answer, and no result is an error."""
    results = target() / "run_results.json"
    results.unlink(missing_ok=True)
    done = subprocess.run(
        [sys.executable, "-c", "from dbt.cli.main import cli; cli()", "--no-version-check", "--log-format-file", "text",
         "--log-path", str(target().parent / "logs"), "build",
         "--target-path", str(target()),
         "--project-dir", str(PROJECT), "--profiles-dir", str(PROJECT),
         *[word for dataset in held for word in ("--exclude", staging(dataset) + "+")]],
        timeout=BUILD_SECONDS, check=False)
    # 1: a model or a test failed; the results tell which.
    if done.returncode not in (0, 1) or not results.exists():
        raise RuntimeError(f"dbt ended with {done.returncode}")
    return (json.loads(results.read_text(encoding="utf-8")),
            json.loads((target() / "manifest.json").read_text(encoding="utf-8")))


def held_back(key, manifest, held):
    """The held datasets that a model reads, also by way of others."""
    names, seen, pending = {staging(dataset): dataset for dataset in held}, set(), [key]
    while pending:
        node = pending.pop()
        if node not in seen:
            seen.add(node)
            pending += manifest["parent_map"].get(node, [])
    return sorted(names[node.split(".")[-1]] for node in seen if node.split(".")[-1] in names)


def restricted(node):
    """The columns that only the data API may read, for clients with the right to them (PRD-026 FR-002)."""
    return sorted(name for name, column in node["columns"].items()
                  if {**column.get("meta", {}), **column.get("config", {}).get("meta", {})}.get("classification")
                  == "RESTRICTED")


def judge(results, manifest, held):
    """What dbt says about each mart: its description in the project and what speaks against it."""
    states = {result["unique_id"]: result["status"] for result in results["results"]}
    tests = [node for node in manifest["nodes"].values() if node["resource_type"] == "test"]
    marts = []
    for key, node in sorted(manifest["nodes"].items()):
        if node["resource_type"] != "model" or node["schema"] != NEXT:
            continue
        failures = [test["name"] for test in tests
                    if key in test["depends_on"]["nodes"] and states.get(test["unique_id"]) not in ("pass", "warn")]
        waiting = held_back(key, manifest, held)
        if waiting:
            failures = [f"the data of {dataset} does not meet its rules" for dataset in waiting]
        elif states.get(key) != "success":
            # It could not be built, or a test of a model that it reads failed.
            broken = {name for name, state in states.items() if state in ("error", "fail")}
            failures = sorted(name.split(".")[2] for name in broken) or ["not built"]
        meta = node["config"].get("meta", {})
        marts.append({"name": node["name"], "owner": meta.get("owner", ""),
                      "refreshedWithinHours": meta.get("refreshed_within_hours", 0),
                      "failures": failures[:20], "rows": 0, "held": bool(waiting),
                      "restricted": restricted(node)})
    return marts


def undescribed(connection, name):
    """The columns of the new table without a description, which dbt stores as their comment (FR-005)."""
    with connection, connection.cursor() as cursor:
        cursor.execute(
            "select attname from pg_attribute where attrelid = %s::regclass and attnum > 0"
            " and not attisdropped and col_description(attrelid, attnum) is null order by attnum",
            (f'{NEXT}."{name}"',))
        return [f"column {row[0]} has no description" for row in cursor.fetchall()]


def grant_open(cursor, table, hidden):
    """Lets dashboards and analysts read the table, or its open columns if it has restricted ones."""
    columns = sql.SQL("")
    if hidden:
        cursor.execute("select attname from pg_attribute where attrelid = %s::regclass and attnum > 0"
                       " and not attisdropped and attname <> all (%s)", (table.as_string(cursor), hidden))
        names = [sql.Identifier(row[0]) for row in cursor.fetchall()]
        if not names:
            return
        columns = sql.SQL("({})").format(sql.SQL(", ").join(names))
    cursor.execute(sql.SQL("grant select {} on {} to etl_open_reader").format(columns, table))


def publish(connection, name, hidden):
    """Puts the new table in place of the published one, in one transaction; returns its rows."""
    tables = {"new": sql.Identifier(NEXT, name), "old": sql.Identifier(PUBLISHED, name),
              "schema": sql.Identifier(PUBLISHED)}
    for attempt in range(1, SWAP_ATTEMPTS + 1):
        try:
            with connection, connection.cursor() as cursor:
                cursor.execute("set local lock_timeout = %s", (LOCK_MILLISECONDS,))
                cursor.execute(sql.SQL("select count(*) from {new}").format(**tables))
                rows = cursor.fetchone()[0]
                # An analyst can have a column with the type of the table, which must not hold it.
                cursor.execute(sql.SQL("drop table if exists {old} cascade").format(**tables))
                cursor.execute(sql.SQL("alter table {new} set schema {schema}").format(**tables))
                cursor.execute(sql.SQL("grant select on {old} to etl_reader").format(**tables))
                grant_open(cursor, tables["old"], hidden)
                return rows
        except errors.LockNotAvailable:
            if attempt == SWAP_ATTEMPTS:
                raise
            threading.Event().wait(PAUSE_SECONDS)
    raise AssertionError("unreachable")


def build(held):
    marts = judge(*run_dbt(held), held)
    connection = psycopg2.connect(
        host=setting("WAREHOUSE_HOST"), port=os.environ.get("ETL_DBT_WAREHOUSE_PORT", "5432"),
        dbname="warehouse", user="etl_dbt", password=setting("WAREHOUSE_PASSWORD"), connect_timeout=10)
    try:
        for mart in marts:
            hidden = mart.pop("restricted")
            if not mart["failures"]:
                mart["failures"] = undescribed(connection, mart["name"])[:20]
            if not mart["failures"]:
                try:
                    mart["rows"] = publish(connection, mart["name"], hidden)
                except errors.LockNotAvailable:
                    mart["failures"] = ["readers did not let go of the published table"]
    finally:
        connection.close()
    return {"marts": marts}


class Handler(BaseHTTPRequestHandler):
    building = threading.Lock()
    timeout = 30

    def answer(self, status, content=None):
        body = b"" if content is None else json.dumps(content).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def held(self):
        """The datasets in the body; None when it is not valid."""
        try:
            if self.headers.get("Transfer-Encoding"):
                return None  # It would read as no body, and nothing would be held.
            size = int(self.headers.get("Content-Length", "0"))
            if size == 0:
                return []
            names = json.loads(self.rfile.read(size))["held"] if size <= MAX_BYTES else None
            return names if all(DATASET.fullmatch(name) for name in names) else None
        except (ValueError, KeyError, TypeError):
            return None

    def do_GET(self):
        self.answer(200 if self.path == "/health" else 404)

    def do_POST(self):
        expected = f"Bearer {setting('PASSWORD')}"
        if not hmac.compare_digest(self.headers.get("Authorization", "").encode(), expected.encode()):
            self.answer(401, {"error": "The password is missing or wrong"})
        elif self.path != "/builds":
            self.answer(404, {"error": "There is only /builds"})
        elif (held := self.held()) is None:
            self.answer(400, {"error": "The body is {\"held\": [names of datasets]}"})
        elif not self.building.acquire(blocking=False):
            self.answer(409, {"error": "A build is running"})
        else:
            try:
                self.answer(200, build(held))
            except Exception as error:  # The message can hold data, so it stays in the log.
                print(f"a build failed: {error!r}", file=sys.stderr, flush=True)
                self.answer(500, {"error": type(error).__name__})
            finally:
                self.building.release()

    def log_message(self, format, *args):
        if self.path != "/health":
            super().log_message(format, *args)


def main(arguments):
    port = int(os.environ.get("ETL_DBT_PORT", "8080"))
    if arguments == ["--health"]:
        with urllib.request.urlopen(f"http://127.0.0.1:{port}/health", timeout=5) as answer:
            return 0 if answer.status == 200 else 1
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
