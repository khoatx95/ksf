#!/usr/bin/env python3
"""Self-test of the restore drill (scripts/restore-drill.py; STD-DB-09, STD-REL-09) with Docker and the
Keychain replaced by a fake.

- The container: the database image of delivery, the database's own network, the backups volume
  read-only, passwords only as environment variables; the generated script is valid sh, restores
  into scratch databases whose names differ from the live one, never drops the live database and
  drops the scratch databases on exit, also after a failure.
- The judgement: a matching drill passes; a restored backup without Flyway history, with a history
  that is not the start of the live one, without runtime grants, with rows the runtime role cannot
  read, or a round trip that differs from the live database fails; a drill that stops fails with its
  reason; writes to the live database repeat the drill, at most 3 times.
- The report: recovery point (backup age) and recovery time (restore duration) and an unsafe
  backup name refused before anything runs.
"""
from datetime import datetime, timezone
import importlib.util
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("restore_drill", REPO / "scripts/restore-drill.py")
drill = importlib.util.module_from_spec(spec)
spec.loader.exec_module(drill)


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


DEMO = {"container": "demo-db", "name": "demo", "owner": "demo", "ownerSecret": "DEMO_DB_PASSWORD",
        "runtime": "demo_app", "runtimeSecret": "DEMO_DB_RUNTIME_PASSWORD", "backups": "demo-db-backups",
        "network": "demo-data"}
SECRETS = {"DEMO_DB_PASSWORD": "owner-secret-1", "DEMO_DB_RUNTIME_PASSWORD": "runtime-secret-2"}
TAKEN = datetime(2026, 12, 17, 12, 0, tzinfo=timezone.utc)
NOW = datetime(2026, 12, 17, 13, 0, tzinfo=timezone.utc)
FLYWAY = {"1": "1:111", "2": "2:222"}


def fingerprint(section, flyway=FLYWAY, users="3", digest="abc", grants=True, constraint="c1"):
    lines = [f"{section}|flyway|{rank}|{value}" for rank, value in flyway.items()]
    lines += [f"{section}|constraint|users.ck_users_status|{constraint}", f"{section}|index|uk_users_email|i1"]
    lines += [f"{section}|grant|users:SELECT|granted"] if grants else []
    lines += [f"{section}|rows|users|{users}", f"{section}|digest|users|{digest}",
              f"{section}|rows|flyway_schema_history|{len(flyway)}"]
    return lines


def output(restored=None, runtime=("users", "3"), live_before=None, copy=None, live_after=None):
    lines = ["backup|file|20261217T120000Z-before-0.2.0.dump", f"backup|modified|{int(TAKEN.timestamp())}",
             "backup|bytes|23103", "time|restore|0.47"]
    lines += restored if restored is not None else fingerprint("restored")
    lines += [f"runtime|{runtime[0]}|{runtime[1]}"] if runtime else []
    lines += live_before if live_before is not None else fingerprint("live-before")
    lines += ["time|dump|0.68", "time|round-trip-restore|0.33"]
    lines += copy if copy is not None else fingerprint("copy")
    lines += live_after if live_after is not None else fingerprint("live-after")
    return "\n".join(lines) + "\n"


class FakeShell:
    def __init__(self, *outputs, status=0, stderr=""):
        self.outputs, self.status, self.stderr = list(outputs), status, stderr
        self.commands, self.envs = [], []

    def run(self, command, env=None, input=None, check=True):
        self.commands.append(list(command))
        self.envs.append(dict(env or {}))
        out = self.outputs.pop(0) if len(self.outputs) > 1 else self.outputs[0]
        return subprocess.CompletedProcess(command, self.status, out, self.stderr)

    def keychain_get(self, name):
        return SECRETS.get(name)


REPORTS = Path(tempfile.mkdtemp(prefix="kbi restore drill "))


def run(sh, backup=None):
    with patch.dict(drill.deliver.SERVICES, {"demo": {"database": DEMO}}, clear=True), \
            patch.object(drill, "REPORTS", REPORTS), patch.dict("os.environ", {}, clear=False):
        for name in SECRETS:
            drill.os.environ.pop(name, None)
        said = []
        outcome = drill.drill("demo", backup, sh=sh, say=said.append, now=lambda: NOW)
    return outcome, said


try:
    # A drill that matches passes, and the container is set up safely.
    sh = FakeShell(output())
    outcome, said = run(sh, "20261217T120000Z-before-0.2.0.dump")
    expect(outcome["result"] == "passed" and outcome["problems"] == [] and outcome["attempts"] == 1,
           f"a matching drill passes: {outcome}")
    command = sh.commands[0]
    expect(command[:3] == ["docker", "run", "--rm"] and drill.deliver.DATABASE_IMAGE in command,
           "a one-off container of the database image")
    expect(command[command.index("--network") + 1] == "kbi-local_demo-data", "on the database's own network")
    expect("kbi-local_demo-db-backups:/backups:ro" in command, "the backups volume is mounted read-only")
    expect(not any(secret in argument for argument in command for secret in SECRETS.values()),
           "no password appears on the command line")
    expect(sh.envs[0] == {"PGPASSWORD": SECRETS["DEMO_DB_PASSWORD"], "RUNTIME_PASSWORD": SECRETS["DEMO_DB_RUNTIME_PASSWORD"]},
           "the passwords reach the container as environment variables")
    expect(["-e", "PGPASSWORD"] == command[command.index("PGPASSWORD") - 1:command.index("PGPASSWORD") + 1],
           "PGPASSWORD is passed by name")
    script = command[-1]
    syntax = subprocess.run(["sh", "-n", "-c", script], capture_output=True, text=True)
    expect(syntax.returncode == 0, f"the drill is valid sh: {syntax.stderr}")
    expect("drill=demo_restore_drill; copy=demo_restore_check" in script and "live=demo;" in script,
           "scratch databases are named apart from the live one")
    expect(not re.search(r"drop database[^;\n]*\$live", script) and "drop database demo\n" not in script,
           "the live database is never dropped")
    expect("trap cleanup EXIT" in script and 'for db in "$drill" "$copy"; do psql -X $H -d "$live" -qtAc "drop database if '
           'exists $db"' in script, "the scratch databases are dropped on exit, also after a failure")
    expect("/backups/20261217T120000Z-before-0.2.0.dump" in script, "the named backup is restored")
    expect("pg_restore $H --clean --if-exists --single-transaction --exit-on-error" in script,
           "the RUNBOOK's restore command")
    expect("pg_dump $H -Fc" in script, "the round trip dumps like delivery does")
    expect(outcome["recoveryPointSeconds"] == 3600 and outcome["recoveryTimeSeconds"] == 0.47
           and outcome["roundTrip"] == {"dumpSeconds": 0.68, "restoreSeconds": 0.33},
           f"recovery point and time are measured: {outcome}")
    expect(outcome["backup"]["takenAt"] == "2026-12-17T12:00:00+00:00" and outcome["flyway"] == ["1:111", "2:222"]
           and outcome["rows"] == {"flyway_schema_history": 2, "users": 3}, f"the report describes the backup: {outcome}")
    expect(json.loads((REPORTS / "demo.json").read_text()) == outcome, "the report is written")

    # Without --backup the newest backup of the volume is restored; the keychain supplies the passwords.
    sh = FakeShell(output())
    run(sh)
    expect("ls -1t /backups/*.dump" in sh.commands[0][-1], "the newest backup by default")

    # Each kind of finding fails the drill.
    failures = {
        "no Flyway history": dict(restored=fingerprint("restored", flyway={})),
        "is not the start of the live one": dict(restored=fingerprint("restored", flyway={"1": "1:999"})),
        "has no grants": dict(restored=fingerprint("restored", grants=False)),
        "reads 2 rows from users, the owner 3": dict(runtime=("users", "2")),
        "can read no table": dict(runtime=None),
        "differs from the live one: digest:users": dict(copy=fingerprint("copy", digest="xyz")),
        "differs from the live one: constraint:users.ck_users_status": dict(copy=fingerprint("copy", constraint="c2")),
        "differs from the live one: rows:users": dict(copy=fingerprint("copy", users="2")),
    }
    for message, change in failures.items():
        outcome, _ = run(FakeShell(output(**change)))
        expect(outcome["result"] == "failed" and any(message in problem for problem in outcome["problems"]),
               f"{message}: {outcome['problems']}")
    # An older backup is fine while its history is the start of the live one.
    outcome, _ = run(FakeShell(output(restored=fingerprint("restored", flyway={"1": "1:111"})
                                      + ["restored|rows|flyway_schema_history|1"])))
    expect(outcome["result"] == "passed", f"an older backup restores: {outcome['problems']}")

    # A drill that stops fails with its reason.
    outcome, _ = run(FakeShell("error|backup|no backup to restore in the volume\n", status=3))
    expect(outcome["result"] == "failed" and "no backup to restore" in outcome["problems"][0], f"{outcome}")
    outcome, _ = run(FakeShell("backup|file|x.dump\n", status=1, stderr="pg_restore: error: could not read"))
    expect(outcome["result"] == "failed" and "could not read" in outcome["problems"][0], f"{outcome}")

    # Writes to the live database repeat the drill.
    changed = output(live_after=fingerprint("live-after", users="4"), copy=fingerprint("copy", users="4"))
    sh = FakeShell(changed, output())
    outcome, said = run(sh)
    expect(outcome["result"] == "passed" and outcome["attempts"] == 2 and len(sh.commands) == 2
           and "repeating" in said[0], f"a live write repeats the drill: {outcome} {said}")
    sh = FakeShell(changed)
    outcome, _ = run(sh)
    expect(outcome["result"] == "failed" and len(sh.commands) == drill.ATTEMPTS
           and "changed during each of 3 attempts" in outcome["problems"][-1], f"at most 3 attempts: {outcome}")

    # Unsafe names are refused before anything runs.
    sh = FakeShell(output())
    try:
        run(sh, "x.dump; rm -rf /backups")
        raise AssertionError("an unsafe backup name is refused")
    except drill.DrillError:
        expect(not sh.commands, "nothing runs for an unsafe backup name")
    try:
        with patch.dict(DEMO, {"name": "demo; drop database demo"}):
            run(FakeShell(output()))
        raise AssertionError("an unsafe database name is refused")
    except drill.DrillError:
        pass
    # Missing passwords are reported, not sent empty.
    with patch.object(FakeShell, "keychain_get", lambda self, name: None):
        try:
            run(FakeShell(output()))
            raise AssertionError("a missing password is refused")
        except drill.DrillError as error:
            expect("DEMO_DB_PASSWORD" in str(error), str(error))
finally:
    shutil.rmtree(REPORTS, ignore_errors=True)

print("Restore drill checks passed: a one-off container of the database image on the database's network with the "
      "backups read-only and passwords only in the environment; valid sh restoring into scratch databases that are "
      "dropped on exit while the live one never is; missing Flyway history, a history that is not the start of the "
      "live one, missing grants, unreadable rows and a round trip that differs fail; a stopped drill fails with its "
      "reason; live writes repeat it at most 3 times; recovery point and time are reported; unsafe names and missing "
      "passwords are refused.")
