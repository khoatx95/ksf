#!/usr/bin/env python3
"""Self-test of backup and restore with object storage (scripts/object_storage.py and backup.py, the
object part of restore-drill.py and deliver-local.py; PRD-002 FR-005, NFR-002, DEC-017), with Docker,
launchd and the Keychain replaced by a fake.

- The generated scripts are valid sh; credentials are never on a command line; only well-formed keys,
  digests and manifest names reach a script.
- A backup dumps the database first and lists the objects from it; a failed object backup fails.
- The drill restores into an empty store with no network and fails when an object the database names
  is missing or has another digest.
- A scheduled run does nothing while the newest backup is young; the LaunchAgent runs hourly.
"""
from datetime import datetime, timezone
import importlib.util
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import sys
import tempfile
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import object_storage as storage  # noqa: E402


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, REPO / "scripts" / file)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


deliver = load("deliver_local", "deliver-local.py")
drill = load("restore_drill", "restore-drill.py")
backup = load("kbi_backup", "backup.py")


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def refused(action, error, message):
    try:
        action()
    except error as raised:
        return str(raised)
    raise AssertionError(message)


CONFIG = deliver.SERVICES["factory"]
OBJECTS = CONFIG["objects"]
# Compose reads the whole file, so the secrets of every service are in the Keychain.
SECRETS = {name: f"value-of-{index}"
           for index, name in enumerate(name for config in deliver.SERVICES.values() for name in config["secrets"])}
ID = "0b0e2c6e-1111-4222-8333-944445555666"
KEY = f"projects/{ID}/artifacts/{ID}"
DIGEST = "a" * 64
DUMP = "20261222T120000Z-manual.dump"


class FakeShell:
    def __init__(self, listing=f"{KEY} {DIGEST}", present="t", objects_status=0, output="", modified=""):
        self.commands, self.envs, self.inputs = [], [], []
        self.listing, self.present, self.objects_status = listing, present, objects_status
        self.output, self.modified = output, modified

    def run(self, command, env=None, input=None, check=True):
        self.commands.append(list(command))
        self.envs.append(dict(env or {}))
        self.inputs.append(input or "")
        out, code = self.output, 0
        if input and "to_regclass" in input:
            out = self.present
        elif input == OBJECTS["listing"]:
            out = self.listing
        elif OBJECTS["image"] in command:
            code = self.objects_status
        elif command[-1].startswith("ls -1t /backups/*.dump"):
            out = self.modified
        if check and code:
            raise deliver.DeliveryError("failed")
        return subprocess.CompletedProcess(command, code, out, "")

    def keychain_get(self, name):
        return SECRETS.get(name)

    def state(self, service):
        return {"current": "localhost:5005/kbi/factory@sha256:" + "c" * 64}


def secret_free(sh):
    return not any(value in str(argument) for command in sh.commands for argument in command
                   for value in SECRETS.values())


def valid_sh(script):
    result = subprocess.run(["sh", "-n", "-c", script], capture_output=True, text=True)
    expect(result.returncode == 0, f"valid sh: {result.stderr}\n{script}")


# The scripts.
for script in (storage.backup_script(OBJECTS, "a.manifest"), storage.restore_script(OBJECTS, "a.manifest"),
               storage.drill_script(OBJECTS, "a.manifest"), storage.bucket_script(OBJECTS),
               drill.script(CONFIG["database"], None, OBJECTS)):
    valid_sh(script)
expect("--aws-sigv4" in storage.CLIENT and "-K /tmp/curlrc" in storage.CLIENT,
       "curl signs requests and reads the credentials from a file")
expect("sha256sum -c" in storage.backup_script(OBJECTS, "a.manifest"), "each copy is checked against its digest")
expect(f"tail -n +{deliver.BACKUPS_KEPT + 1}" in storage.backup_script(OBJECTS, "a.manifest")
       and storage.MANIFESTS_KEPT == deliver.BACKUPS_KEPT, "as many manifests as dumps are kept")
expect(storage.manifest_name(DUMP) == "20261222T120000Z-manual.manifest", "a manifest carries the dump's name")
for unsafe in ("x y.dump", "../x.dump", "x;rm.dump"):
    refused(lambda: storage.manifest_name(unsafe), storage.ObjectStorageError, f"{unsafe} is refused")
for unsafe in (f"{KEY}; rm -rf / {DIGEST}", f"{KEY} {DIGEST[:-1]}", "projects/../x " + DIGEST):
    refused(lambda: storage.entries(unsafe), storage.ObjectStorageError, f"{unsafe} is refused")

# Backup: the dump first, then the objects the database names.
sh = FakeShell()
saved = deliver.backup_all(sh, SECRETS, CONFIG, "manual")
expect(saved.endswith("-manual.dump") and "pg_dump" in sh.commands[0][-1], "the database is dumped first")
copy = sh.commands[-1]
expect(OBJECTS["image"] in copy and sh.inputs[-1] == f"{KEY} {DIGEST}\n", "the listed objects are copied")
expect("kbi-local_factory-objects" in copy and "kbi-local_factory-store-backups:/backups" in copy,
       "on the store's network into its backups volume")
expect(saved.removesuffix(".dump") in copy[-1], "the manifest belongs to the dump")
expect(secret_free(sh), "no secret on a command line")

sh = FakeShell(present="f")
deliver.backup_all(sh, SECRETS, CONFIG, "manual")
expect(sh.inputs[-1] == "" and not any(entry == OBJECTS["listing"] for entry in sh.inputs),
       "before the schema has artifacts, the backup holds none")

message = refused(lambda: deliver.backup_all(FakeShell(objects_status=4, output="error|objects|missing\n"),
                                             SECRETS, CONFIG, "manual"),
                  deliver.DeliveryError, "a failed object backup fails the backup")
expect("missing" in message, message)


# The drill.
def drilled(result_lines, named, status=0):
    sections = {"backup": {"file": DUMP}, "artifact": named}
    sh = FakeShell(objects_status=status, output=result_lines)
    return drill.object_drill(sh, OBJECTS, sections), sh


(count, found), sh = drilled(f"object|{KEY}|{DIGEST}\n", {KEY: DIGEST})
expect(count == 1 and not found, f"a restored object passes: {found}")
command = sh.commands[0]
expect(command[command.index("--network") + 1] == "none", "the drill's store has no network")
expect("kbi-local_factory-store-backups:/backups:ro" in command, "the backups are read-only")
expect("20261222T120000Z-manual.manifest" in command[-1], "the manifest of the drilled dump is restored")
(_, found), _ = drilled("", {KEY: DIGEST})
expect("were not restored" in found[0], f"a missing object fails: {found}")
(_, found), _ = drilled(f"object|{KEY}|{'b' * 64}\n", {KEY: DIGEST})
expect("were not restored" in found[0], f"another digest fails: {found}")
(_, found), _ = drilled("error|objects|no manifest x\n", {KEY: DIGEST}, status=3)
expect("no manifest x" in found[0], f"a missing manifest fails: {found}")
(count, found), sh = drilled("", {})
expect(count == 0 and not found and not sh.commands, "a database that names no object needs no store")
parsed = drill.parse(f"artifact|{KEY}|{DIGEST}\n")
expect(parsed["artifact"] == {KEY: DIGEST}, f"the database's object lines are read: {parsed}")
sed = drill.object_rows(OBJECTS).split("| sed ")[1].split("\n")[0]
piped = subprocess.run(["sh", "-c", f"printf '%s\\n' '{KEY} {DIGEST}' | sed {sed}"], capture_output=True, text=True)
expect(piped.stdout.strip() == f"artifact|{KEY}|{DIGEST}", f"listing lines become drill lines: {piped.stdout}")

# Restore into the running store.
with patch.dict("os.environ", {}, clear=False), patch.object(deliver, "ensure_secrets", lambda sh, say: dict(SECRETS)):
    for name in SECRETS:
        os.environ.pop(name, None)
    sh = FakeShell(output=f"object|{KEY}|{DIGEST}\n")
    expect(backup.restore_objects("factory", "a.manifest", sh=sh, say=lambda _: None) == 1, "objects are restored")
    expect(secret_free(sh), "no secret on a command line")
    expect(any("s3.bucket.create" in str(part) for command in sh.commands for part in command),
           "the bucket is created first")
    refused(lambda: backup.restore_objects("factory", "a b.manifest", sh=FakeShell(), say=lambda _: None),
            storage.ObjectStorageError, "an unsafe manifest name is refused")

    # A scheduled run.
    now = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
    young, old = str(int(now.timestamp()) - 3600), str(int(now.timestamp()) - 24 * 3600)
    sh = FakeShell(modified=young)
    expect(backup.back_up("factory", 23, sh=sh, say=lambda _: None, now=lambda: now) is None and len(sh.commands) == 1,
           "a young backup is left alone")
    for modified in (old, ""):
        saved = backup.back_up("factory", 23, sh=FakeShell(modified=modified), say=lambda _: None, now=lambda: now)
        expect(saved and saved.endswith("-scheduled.dump"), f"an old or missing backup is renewed: {saved}")
    with patch.object(FakeShell, "keychain_get", lambda self, name: None):
        refused(lambda: backup.back_up("factory", sh=FakeShell()), backup.BackupError,
                "a missing secret is reported, not created")

directory = Path(tempfile.mkdtemp(prefix="kbi agents "))
try:
    sh = FakeShell()
    with patch.object(shutil, "which", lambda name: "/usr/local/bin/docker"):
        backup.schedule("factory", sh=sh, say=lambda _: None, directory=directory)
    file = directory / "local.kbi.backup.factory.plist"
    agent = plistlib.loads(file.read_bytes())
    expect(agent["StartInterval"] == 3600 and agent["RunAtLoad"] is True, "looks every hour and at login")
    expect(agent["ProgramArguments"][-3:] == ["factory", "--if-older-than", "23"], "backs up before 24 hours pass")
    expect(secret_free(sh) and not any(value in file.read_text() for value in SECRETS.values()),
           "the agent holds no secret")
    expect(sh.commands[-1][:2] == ["launchctl", "bootstrap"], "the agent is loaded")
    backup.unschedule("factory", sh=sh, say=lambda _: None, directory=directory)
    expect(not file.exists() and sh.commands[-1][:2] == ["launchctl", "bootout"], "and can be removed")
finally:
    shutil.rmtree(directory, ignore_errors=True)

compose = (REPO / "deploy/local/compose.yaml").read_text()
expect(f"image: {OBJECTS['image']}" in compose, "the store's image is the one Compose runs")
valid = storage.ENTRY.match(f"{KEY} {DIGEST}")
expect(valid, "the key layout of the service")

print("Backup checks passed: valid sh with credentials only in the environment and only well-formed names; the "
      "database is dumped before its objects are copied; the drill restores into an empty store without a network "
      "and fails on a missing or altered object; scheduled runs keep backups under 24 hours apart.")
