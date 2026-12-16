"""Writes the corpus benchmark page (docs/benchmark-<version>.md) to stdout.

Usage: python3 -I tools/e2e/benchmark_report.py --reports <dir>... --corpus <corpus.json> [--findings <md>] [--version <v>]
           (--state <STATE.md> | --queue-log <queue.log>... [--logs <logs dir>...])
Reads one Stryker report per repo (<name>.json, from the last --reports dir that has it), the corpus entries (type,
module, url) and either the STATE.md results table (status PASS/FAIL/SKIP, notes) or the queue.log files of tools/e2e/queue.sh,
whose repo logs (--logs) classify the runs that stopped. The hand-written sections come from the findings file.
Exits 1 when the totals do not add up or the findings file still has [[placeholders]].
"""
import argparse
import json
import re
import statistics
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
from benchmark_queue import queue_rows  # noqa: E402 (python -I leaves the script's directory off the path)

STATUSES = ["Killed", "Survived", "NoCoverage", "Timeout", "RuntimeError"]
TIME = re.compile(r"(\d+)m\s*(\d+)s|(\d+(?:\.\d+)?)\s*min")


def load(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def cell(text):
    return str(text).replace("|", "\\|").replace("<", "&lt;").replace(">", "&gt;")


def short(text, limit=220):
    return text if len(text) <= limit else text[:limit].rsplit(" ", 1)[0] + " ..."


def minutes(notes):
    """The last duration written in the notes, so a re-run's time wins over the first run's."""
    found = TIME.findall(notes)
    if not found:
        return None
    m, s, plain = found[-1]
    return int(m) + int(s) / 60 if m else float(plain)


def state_rows(text):
    section = re.search(r"^## Results\n(.*?)(?=^## |\Z)", text, re.S | re.M)
    rows = []
    for line in (section.group(1) if section else "").splitlines():
        if not line.startswith("| ") or line.startswith("| repo "):
            continue
        c = [x.strip() for x in line.strip().strip("|").split("|", 6)]
        c += [""] * (7 - len(c))
        rows.append({"name": c[0], "type": c[1], "status": c[2].upper(), "notes": c[6]})
    return rows


def report_stats(path):
    counts, survivors, operators = Counter(), Counter(), Counter()
    report = load(path)
    for f in report.get("files", {}).values():
        for m in f.get("mutants", []):
            counts[m["status"]] += 1
            operators[m["mutatorName"]] += 1
            if m["status"] == "Survived":
                survivors[m["mutatorName"]] += 1
    return counts, survivors, operators, report.get("config", {})


def score(counts):
    scorable = sum(counts.values()) - counts["RuntimeError"]
    return (counts["Killed"] + counts["Timeout"]) / scorable if scorable else None


def collect(reports, corpus, source_rows):
    entries = {e["name"]: e for e in load(corpus)["repos"]}
    rows = []
    for r in source_rows:
        entry = entries.get(r["name"], {})
        path = next((p for p in (Path(d) / f"{r['name']}.json" for d in reversed(list(reports))) if p.exists()), None)
        stats = report_stats(path) if path else (Counter(), Counter(), Counter(), {})
        module = entry.get("module") or (re.search(r":[\w:.-]+", r["notes"]) or [""])[0]
        rows.append({**r, "type": entry.get("type") or r["type"], "module": module, "url": entry.get("url"),
                     "counts": stats[0], "survivors": stats[1], "operators": stats[2], "config": stats[3],
                     "minutes": r["minutes"] if r.get("minutes") is not None else minutes(r["notes"])})
    return rows


def pct(n, d):
    return f"{n / d:.1%}" if d else "-"


def table(head, body):
    return ["| " + " | ".join(head) + " |", "|" + "---|" * len(head)] + ["| " + " | ".join(r) + " |" for r in body]


def repo_cell(r):
    return f"[{r['name']}]({r['url']})" if r["url"] else r["name"]


def stopped_causes(text):
    """Hand-written causes: one "- repo: cause" line per run that stopped before a report."""
    return dict(re.findall(r"^- ([\w.-]+): (.+)$", text, re.M))


def tested_table(ran):
    head = ["Repo", "Type", "Module", "Mutants", "Killed", "Survived", "No coverage", "Timeout", "Error", "Score", "Minutes", "Status"]
    body = []
    for r in sorted(ran, key=lambda r: r["name"]):
        c, n = r["counts"], sum(r["counts"].values())
        counted = [str(c[s]) if n else "-" for s in STATUSES]
        s = score(c)
        body.append([repo_cell(r), r["type"], cell(r["module"]) or "-", str(n) if n else "-", *counted,
                     f"{s:.1%}" if s is not None else "-", f"{r['minutes']:.1f}" if r["minutes"] is not None else "-", r["status"]])
    return table(head, body)


def aggregates(ran):
    total = sum((r["counts"] for r in ran), Counter())
    mutants = sum(total.values())
    scores = [score(r["counts"]) for r in ran if score(r["counts"]) is not None]
    times = [r["minutes"] for r in ran if r["minutes"] is not None]
    survivors = sum((r["survivors"] for r in ran), Counter())
    operators = sum((r["operators"] for r in ran), Counter())
    lines = [
        f"- Repos with a report: {len(ran)}; mutants: {mutants}; "
        + ", ".join(f"{s} {total[s]}" for s in STATUSES),
        f"- Score over all mutants: {pct(total['Killed'] + total['Timeout'], mutants - total['RuntimeError'])}",
        f"- Per-repo score: median {statistics.median(scores):.1%}, mean {statistics.mean(scores):.1%}" if scores else "",
        f"- Wall time per repo (minutes, build included): median {statistics.median(times):.1f}, mean {statistics.mean(times):.1f}"
        if times else "",
        f"- NO_COVERAGE share of all mutants: {pct(total['NoCoverage'], mutants)}",
        "",
        "Survivors by operator:",
        "",
    ]
    body = [[op, str(operators[op]), str(n), pct(n, operators[op]), pct(n, total["Survived"])]
            for op, n in survivors.most_common()]
    check(total, ran, survivors, operators)
    return lines + table(["Operator", "Mutants", "Survived", "Survival rate", "Share of survivors"], body)


def check(total, ran, survivors, operators):
    problems = []
    for r in ran:
        c, config = r["counts"], r["config"]
        expected = [c["Killed"], c["Timeout"], c["Survived"], c["NoCoverage"], c["RuntimeError"]]
        written = [config.get(k) for k in ("killed", "timedOut", "survived", "noCoverage", "error")]
        if config and written != expected:
            problems.append(f"{r['name']}: report counts {written} differ from its mutants {expected}")
    if sum(total.values()) != sum(operators.values()):
        problems.append("statuses and operators count different mutants")
    if sum(survivors.values()) != total["Survived"]:
        problems.append("survivors by operator do not add up to the Survived total")
    if set(total) - set(STATUSES):
        problems.append(f"unknown statuses {sorted(set(total) - set(STATUSES))}")
    if problems:
        sys.exit("benchmark_report self-check failed: " + "; ".join(problems))


def sections(path):
    text = Path(path).read_text(encoding="utf-8") if Path(path).exists() else ""
    parts = re.split(r"^## (.+)$", text, flags=re.M)
    return {title.strip(): body.strip() for title, body in zip(parts[1::2], parts[2::2])}


REQUIRED = ["Runs that did not finish", "Setup", "Noise", "What the run found", "Examples of test gaps", "Limits"]
METHOD = [
    "- Repos: public Kotlin projects on GitHub, chosen for popularity and for a Gradle module with its own JUnit tests.",
    "- Run: MutKt ran on one module of the repo. A run that produced a mutation report is in the results table; "
    "one that stopped before a report is listed with its cause, and a repo that was not run under skipped.",
    "- Harness: tools/e2e/run.sh with a corpus file (see Reproduction); MutKt built from this repository's master "
    "(see Setup), one module and one or more packages per repo (targetClasses).",
    "- Score: (Killed + Timeout) / (mutants - Error); NoCoverage counts against it.",
    "- Minutes: wall time of the run, dependency download and build included, as noted in the run log (not published).",
]
REPRODUCTION = (
    "The corpus file (with the commit of each repo) and the run log are not published; the per-repo numbers are in the "
    "results table. `tools/e2e/run.sh --corpus <corpus.json> <name>` runs one repo from a corpus file in the format of "
    "`tools/e2e/corpus.json`, and the tables above come from `tools/e2e/benchmark_report.py` (see `tools/e2e/README.md`)."
)


def fail(message):
    sys.exit("benchmark_report self-check failed: " + message)


def classify(rows, hand):
    """Splits the rows by outcome and returns the causes of the stopped runs; exits 1 when an input is incomplete."""
    by = {s: [r for r in rows if r["status"] == s] for s in ("PASS", "FAIL", "SKIP")}
    if sum(len(v) for v in by.values()) != len(rows):
        fail("a row is neither PASS, FAIL nor SKIP")
    if [r["name"] for r in by["PASS"] if not r["counts"]]:
        fail("a PASS row has no report")
    missing = [s for s in REQUIRED if not hand.get(s)]
    if missing:
        fail(f"the findings file has no section {missing}")
    if any("[[" in body for body in hand.values()):
        fail("the findings file still has [[placeholders]]")
    stopped = [r for r in by["FAIL"] if not r["counts"]]
    # A cause written in the findings file wins over the class found in the repo's log.
    causes = {r["name"]: r.get("cause") for r in stopped} | stopped_causes(hand["Runs that did not finish"])
    if [r["name"] for r in stopped if not causes[r["name"]]]:
        fail(f"no cause for the stopped runs {[r['name'] for r in stopped if not causes[r['name']]]} in the findings file")
    return by, stopped, causes


def failure_classes(stopped, causes, note):
    """The classes of a queue.log run, with the hand-written note on them; nothing for a STATE.md run."""
    if not note:
        return []
    counts = Counter(causes[r["name"]] for r in stopped)
    body = [[cell(c), str(n), pct(n, len(stopped))] for c, n in counts.most_common()]
    return ["Failures by class:", "", *table(["Class", "Runs", "Share"], body), "", note, "", "Each run:", ""]


def build(reports, corpus, state, findings, queue_logs=(), logs=(), version="0.6.1"):
    hand = sections(findings)
    dirs = [reports] if isinstance(reports, (str, Path)) else reports
    source = queue_rows(queue_logs, logs) if queue_logs else state_rows(Path(state).read_text(encoding="utf-8"))
    by, stopped, causes = classify(collect(dirs, corpus, source), hand)
    ran = [r for r in by["PASS"] + by["FAIL"] if r["counts"]]
    types = Counter(r["type"] for r in ran)
    stopped_rows = [[r["name"], r["type"], cell(causes[r["name"]])] for r in stopped]
    skipped_rows = [[r["name"], r["type"], cell(short(r["notes"]))] for r in by["SKIP"]]
    out = [
        f"# Corpus benchmark, MutKt {version}", "",
        "MutKt run on popular open-source Kotlin JVM and Android projects, with each project's own tests and no change to them.", "",
        "## Method", "", *METHOD, "",
        "## Setup", "", hand["Setup"], "",
        "## Summary", "",
        f"Repos with a mutation report: {len(ran)}", "",
        f"Ran but stopped before a report: {len(stopped)} (causes in the table)", "",
        f"Skipped: {len(by['SKIP'])}", "",
        "Types with a report: " + ", ".join(f"{t} {n}" for t, n in types.most_common()), "",
        "## Results", "", *tested_table(ran), "",
        "### Ran but stopped before a report", "",
        *failure_classes(stopped, causes, hand["Runs that did not finish"] if queue_logs else ""),
        *table(["Repo", "Type", "Cause"], stopped_rows), "",
        "### Skipped", "", *table(["Repo", "Type", "Reason"], skipped_rows), "",
        "## Aggregates", "", *aggregates(ran), "",
        "### Generated-code noise", "", hand["Noise"], "",
        "## What the run found", "", hand["What the run found"], "",
        "## Examples of test gaps", "", hand["Examples of test gaps"], "",
        "## Limits", "", hand["Limits"], "",
        "## Reproduction", "", REPRODUCTION, "",
    ]
    return "\n".join(out)


def main(argv):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--reports", required=True, action="append")
    p.add_argument("--corpus", required=True)
    p.add_argument("--state")
    p.add_argument("--queue-log", action="append", default=[])
    p.add_argument("--logs", action="append", default=[])
    p.add_argument("--version", default="0.6.1")
    p.add_argument("--findings")
    a = p.parse_args(argv)
    if bool(a.state) == bool(a.queue_log):
        p.error("give exactly one of --state and --queue-log")
    findings = a.findings or str(ROOT / "docs" / f"benchmark-findings-{a.version}.md")
    sys.stdout.write(build(a.reports, a.corpus, a.state, findings, a.queue_log, a.logs, a.version))


if __name__ == "__main__":
    main(sys.argv[1:])
