"""Rows of the run log written by tools/e2e/queue.sh, and the class of each run that stopped before a report."""
import re
from pathlib import Path

LINE = re.compile(r"^(\S+) status=(\w+) rc=\S+ minutes=(\d+)(?: seconds=\d+)? report=\w+ reason=(.*)$", re.M)
# First match wins; the patterns run on the repo's own log, which holds more than the truncated reason of the run log.
CLASSES = [
    ("Git checkout or network failed", re.compile(r"fatal: unable to|Could not resolve host|early EOF|RPC failed")),
    ("Android Gradle plugin below 8.4 refused", re.compile(r"MutKt requires Android Gradle plugin")),
    ("Baseline red, the project's tests fail on the original classes", re.compile(r"The tests fail on the original classes")),
]
TIMEOUT = "Outer time limit of the runner"
OTHER = "Build failed, other"


def log_text(name, log_dirs):
    path = next((Path(d) / f"{name}.log" for d in reversed(list(log_dirs)) if (Path(d) / f"{name}.log").exists()), None)
    return path.read_text(encoding="utf-8", errors="replace") if path else ""


def failure_class(reason, log):
    if reason.startswith("timeout after"):
        return TIMEOUT
    return next((label for label, pattern in CLASSES if pattern.search(log)), OTHER)


def queue_rows(queue_logs, log_dirs):
    """One row per repo; a later line of a repo (a re-run) replaces the earlier one."""
    rows = {}
    for path in queue_logs:
        for name, status, minutes, reason in LINE.findall(Path(path).read_text(encoding="utf-8")):
            cause = failure_class(reason, log_text(name, log_dirs)) if status == "FAIL" else ""
            rows[name] = {"name": name, "type": "", "status": status, "notes": reason, "minutes": float(minutes), "cause": cause}
    return list(rows.values())
