#!/usr/bin/env python3
"""Keep local verification from filling the disk or hanging (DEC-009).

A full disk stops Docker from answering, and commands that wait for it never return. So a check that
needs Docker starts only with enough free space and a Docker that answers, and is stopped when free
space runs low. Every check is stopped after a time limit.

KBI_MIN_FREE_GB and KBI_CHECK_TIMEOUT (seconds) override the start requirement and the time limit.
"""
import contextlib
import os
import shutil
import signal
import subprocess
import time

MIN_FREE_GB = 5  # to start a Docker check
FLOOR_GB = 1  # below this a running Docker check is stopped, before Docker stops answering
CHECK_TIMEOUT = 3600
DOCKER_REPLY = 20
TIMED_OUT = 124


def free_gb(path):
    return shutil.disk_usage(path).free / 1e9


def problem(path, run=subprocess.run):
    """Why a Docker check must not start, or None."""
    minimum, free = float(os.environ.get("KBI_MIN_FREE_GB", MIN_FREE_GB)), free_gb(path)
    if free < minimum:
        return (f"{free:.1f} GB free on the disk, below the {minimum:g} GB a Docker check needs (KBI_MIN_FREE_GB). "
                "Free space, for example with `docker builder prune` and `docker image prune`.")
    try:
        result = run(["docker", "version", "--format", "{{.Server.Version}}"], capture_output=True,
                     timeout=DOCKER_REPLY)
    except subprocess.TimeoutExpired:
        return f"Docker did not answer within {DOCKER_REPLY} s; restart Docker."
    except OSError as error:
        return f"Docker cannot be run: {error}"
    return "Docker is not running." if result.returncode else None


def stop(process):
    """Stop a process started in its own session, with everything it started; returns its output."""
    output = ""
    for number in (signal.SIGTERM, signal.SIGKILL):
        with contextlib.suppress(ProcessLookupError, PermissionError):
            os.killpg(process.pid, number)
        with contextlib.suppress(subprocess.TimeoutExpired):
            output = process.communicate(timeout=10)[0]
    return output


def bounded(command, cwd, env, disk=None, poll=30):
    """Run a command; returns its exit code and combined output. It is stopped, with everything it
    started, after the time limit, or, when `disk` is a path, when free space there runs low."""
    limit = float(os.environ.get("KBI_CHECK_TIMEOUT", CHECK_TIMEOUT))
    process = subprocess.Popen(command, cwd=cwd, env=env, text=True, stdin=subprocess.DEVNULL,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True)
    deadline = time.monotonic() + limit
    try:
        while True:
            try:
                output = process.communicate(timeout=max(0.1, min(poll, deadline - time.monotonic())))[0]
                return process.returncode, output
            except subprocess.TimeoutExpired:
                if time.monotonic() >= deadline:
                    reason = f"it exceeded the time limit of {limit:g} s (KBI_CHECK_TIMEOUT)"
                elif disk and free_gb(disk) < FLOOR_GB:
                    reason = f"less than {FLOOR_GB} GB is free on the disk"
                else:
                    continue
                return TIMED_OUT, f"{stop(process)}\nStopped: {reason}.\n"
    except BaseException:  # Ctrl-C or a signal: the command has its own session, so stop it here.
        stop(process)
        raise
