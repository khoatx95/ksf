#!/usr/bin/env python3
"""Back up a service of the local deployment, restore its objects, and schedule the backups
(PRD-002 FR-005, NFR-002; DEC-013 K26 Q2, DEC-017).

Usage: python3 scripts/backup.py <service> [--if-older-than HOURS]
       python3 scripts/backup.py <service> --restore-objects <file>.manifest
       python3 scripts/backup.py <service> --schedule | --unschedule

A backup is a pg_dump of the database and, for a service with object storage, a copy of every object
the database names, both in volumes of the deployment; the last 5 are kept. The database and the
object store must be running. With --if-older-than, nothing is done while the newest dump is younger.

--restore-objects copies the objects of one backup back into the running store, creating the bucket
first; restore the database of the same name beforehand (services/<service>/RUNBOOK.md).

--schedule installs a macOS LaunchAgent for this user that looks every hour and backs up when the
newest dump is older than 23 hours, so backups are at most 24 hours apart while the machine is on and
Docker runs. It logs to ~/Library/Logs/kbi-backup-<service>.log. --unschedule removes it.
"""
import argparse
from datetime import datetime, timezone
import importlib.util
import os
from pathlib import Path
import plistlib
import shutil
import sys

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import object_storage  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
sys.modules.setdefault("deliver_local", deliver)
spec.loader.exec_module(deliver)

AGENTS = Path.home() / "Library/LaunchAgents"
LOGS = Path.home() / "Library/Logs"
EVERY_SECONDS = 3600
DUE_AFTER_HOURS = 23


class BackupError(Exception):
    pass


def secrets_of(sh, config):
    """The service's secrets from the environment or the Keychain; none is created here."""
    env = {}
    for name in config["secrets"]:
        value = os.environ.get(name) or sh.keychain_get(name)
        if not value:
            raise BackupError(f"no {name} in the environment or the Keychain (kbi-local/{name}); "
                              "deliver the service first")
        env[name] = value
    return env


def newest_age_hours(sh, database, now):
    """The age of the newest dump in the backups volume, or None without one."""
    command = ["docker", "run", "--rm", "--network", "none", "-v",
               f"{deliver.PROJECT}_{database['backups']}:/backups:ro", deliver.database_image(database), "sh", "-c",
               "ls -1t /backups/*.dump 2>/dev/null | head -n 1 | xargs -r stat -c %Y"]
    modified = sh.run(command).stdout.strip()
    return (now.timestamp() - int(modified)) / 3600 if modified else None


def back_up(service, older_than=None, sh=None, say=print, now=lambda: datetime.now(timezone.utc)):
    sh = sh or deliver.Shell()
    config = deliver.SERVICES[service]
    if older_than is not None:
        age = newest_age_hours(sh, config["database"], now())
        if age is not None and age < older_than:
            return None
    saved = deliver.backup_all(sh, secrets_of(sh, config), config, "scheduled" if older_than else "manual")
    say(f"{now().isoformat(timespec='seconds')} {service}: backup {saved}")
    return saved


def restore_objects(service, manifest, sh=None, say=print):
    sh = sh or deliver.Shell()
    config = deliver.SERVICES[service]
    objects = config.get("objects")
    if not objects:
        raise BackupError(f"{service} has no object storage")
    env = secrets_of(sh, config)
    # Compose reads the whole file, so every service needs its variables.
    compose_env = deliver.ensure_secrets(sh, say)
    for name, other in deliver.SERVICES.items():
        compose_env[other["image"]] = sh.state(name).get("current", "scratch")
    deliver.provision_bucket(sh, compose_env, objects)
    count = object_storage.restore(sh, env, objects, f"{deliver.PROJECT}_{objects['network']}",
                                   f"{deliver.PROJECT}_{objects['backups']}", manifest)
    say(f"{service}: {count} object(s) restored from {manifest}")
    return count


def agent(service):
    return f"local.kbi.backup.{service}"


def agent_definition(service, path):
    """The LaunchAgent; launchd gives a job a bare PATH, so the current one is written into it."""
    log = str(LOGS / f"kbi-backup-{service}.log")
    return {
        "Label": agent(service),
        "ProgramArguments": [sys.executable, str(REPO / "scripts/backup.py"), service,
                             "--if-older-than", str(DUE_AFTER_HOURS)],
        "EnvironmentVariables": {"PATH": path},
        "StartInterval": EVERY_SECONDS,
        "RunAtLoad": True,
        "StandardOutPath": log,
        "StandardErrorPath": log,
    }


def schedule(service, sh=None, say=print, directory=AGENTS):
    sh = sh or deliver.Shell()
    if not shutil.which("docker"):
        raise BackupError("docker is not on PATH")
    directory.mkdir(parents=True, exist_ok=True)
    file = directory / f"{agent(service)}.plist"
    file.write_bytes(plistlib.dumps(agent_definition(service, os.environ["PATH"])))
    domain = f"gui/{os.getuid()}"
    sh.run(["launchctl", "bootout", f"{domain}/{agent(service)}"], check=False)
    sh.run(["launchctl", "bootstrap", domain, str(file)])
    say(f"{service}: backups scheduled ({file})")


def unschedule(service, sh=None, say=print, directory=AGENTS):
    sh = sh or deliver.Shell()
    sh.run(["launchctl", "bootout", f"gui/{os.getuid()}/{agent(service)}"], check=False)
    (directory / f"{agent(service)}.plist").unlink(missing_ok=True)
    say(f"{service}: no backups scheduled")


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", choices=sorted(n for n, c in deliver.SERVICES.items() if "database" in c))
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--if-older-than", type=float, metavar="HOURS")
    action.add_argument("--restore-objects", metavar="MANIFEST")
    action.add_argument("--schedule", action="store_true")
    action.add_argument("--unschedule", action="store_true")
    args = parser.parse_args(argv)
    try:
        if args.schedule:
            schedule(args.service)
        elif args.unschedule:
            unschedule(args.service)
        elif args.restore_objects:
            restore_objects(args.service, args.restore_objects)
        else:
            back_up(args.service, args.if_older_than)
    except (BackupError, deliver.DeliveryError, object_storage.ObjectStorageError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
