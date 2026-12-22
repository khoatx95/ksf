"""Approval checks shared by verifiers whose exceptions must cite a decided record.

A record under knowledge/decisions/ approves an exception only when it is decided and
contains the identical JSON scope in a fenced block named for the verifier (for example
`pmd-exception`). Examples inside other code blocks never count as a decided status.
"""
from datetime import date
import json
import re

DECISION_PATH = re.compile(r"knowledge/decisions/DEC-\d{3,}[-\w]*\.md")


def is_decided(text):
    """True when the record's only status line outside code blocks says decided."""
    metadata = re.sub(r"```.*?```", "", text, flags=re.S)
    return re.findall(r"^- Status: (\w+)\s*$", metadata, re.M) == ["decided"]


def read_decided(repo, decision, label):
    """Return the text of `decision`, a decided record under knowledge/decisions/."""
    if not isinstance(decision, str) or not DECISION_PATH.fullmatch(decision):
        raise ValueError(f"Invalid decision path for {label}: {decision}")
    path = (repo / decision).resolve()
    if not path.is_relative_to((repo / "knowledge/decisions").resolve()):
        raise ValueError("Decision path leaves knowledge/decisions")
    if not path.is_file():
        raise ValueError(f"{label} decision does not exist: {decision}")
    text = path.read_text(encoding="utf-8")
    if not is_decided(text):
        raise ValueError(f"{label} decision is not decided: {decision}")
    return text


def require_scope(repo, entry, block, label):
    """Require entry["decision"] to be decided and to record `entry` in a `block` code block."""
    text = read_decided(repo, entry["decision"], label)
    scopes = [json.loads(body) for body in re.findall(rf"```{re.escape(block)}\s*\n(.*?)\n```", text, re.S)]
    if entry not in scopes:
        raise ValueError(f"{label} scope is absent from decision: {entry['decision']}")
    return entry["decision"]


def require_unexpired(entry, label):
    """Require entry["expires"], an ISO date; approval ends at the start of that date."""
    try:
        expires = date.fromisoformat(entry["expires"])
    except (TypeError, ValueError):
        raise ValueError(f"{label} has an invalid expiry date: {entry.get('expires')}") from None
    if expires <= date.today():
        raise ValueError(f"{label} expired on {expires.isoformat()}")
