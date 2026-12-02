"""Writes the corpus benchmark page (docs/benchmark-0.6.1.md) to stdout.

Usage: python3 -I tools/e2e/benchmark_report.py --reports <dir> --corpus <corpus.json> --state <STATE.md> [--findings <md>]
Reads one Stryker report per repo (<name>.json), the corpus entries (type, module, url) and the STATE.md results table
(status PASS/FAIL/SKIP, notes). The hand-written sections come from the findings file. Exits 1 when the totals do not add up.
"""
import argparse
import json
import re
import statistics
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
STATUSES = ["Killed", "Survived", "NoCoverage", "Timeout", "RuntimeError"]
TIME = re.compile(r"(\d+)m\s*(\d+)s|(\d+(?:\.\d+)?)\s*min")
TODO = "_To be written._"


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


def collect(reports, corpus, state):
    entries = {e["name"]: e for e in load(corpus)["repos"]}
    rows = []
    for r in state_rows(Path(state).read_text(encoding="utf-8")):
        entry = entries.get(r["name"], {})
        path = Path(reports) / f"{r['name']}.json"
        stats = report_stats(path) if path.exists() else (Counter(), Counter(), Counter(), {})
        module = entry.get("module") or (re.search(r":[\w:.-]+", r["notes"]) or [""])[0]
        rows.append({**r, "type": entry.get("type") or r["type"], "module": module, "url": entry.get("url"),
                     "counts": stats[0], "survivors": stats[1], "operators": stats[2], "config": stats[3], "minutes": minutes(r["notes"])})
    return rows


def pct(n, d):
    return f"{n / d:.1%}" if d else "-"


def table(head, body):
    return ["| " + " | ".join(head) + " |", "|" + "---|" * len(head)] + ["| " + " | ".join(r) + " |" for r in body]


def repo_cell(r):
    return f"[{r['name']}]({r['url']})" if r["url"] else r["name"]


def tested_table(tested):
    head = ["Repo", "Type", "Module", "Mutants", "Killed", "Survived", "No coverage", "Timeout", "Error", "Score", "Minutes", "Status"]
    body = []
    for r in sorted(tested, key=lambda r: r["name"]):
        c, n = r["counts"], sum(r["counts"].values())
        counted = [str(c[s]) if n else "-" for s in STATUSES]
        s = score(c)
        body.append([repo_cell(r), r["type"], cell(r["module"]) or "-", str(n) if n else "-", *counted,
                     f"{s:.1%}" if s is not None else "-", f"{r['minutes']:.1f}" if r["minutes"] else "-", r["status"]])
    return table(head, body)


def aggregates(ran):
    total = sum((r["counts"] for r in ran), Counter())
    mutants = sum(total.values())
    scores = [score(r["counts"]) for r in ran if score(r["counts"]) is not None]
    times = [r["minutes"] for r in ran if r["minutes"]]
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


def build(reports, corpus, state, findings):
    rows = collect(reports, corpus, state)
    by = {s: [r for r in rows if r["status"] == s] for s in ("PASS", "FAIL", "SKIP")}
    tested = by["PASS"] + by["FAIL"]
    ran = [r for r in tested if r["counts"]]
    if len(tested) + len(by["SKIP"]) != len(rows):
        sys.exit("benchmark_report self-check failed: a STATE.md row is neither PASS, FAIL nor SKIP")
    hand = sections(findings)
    types = Counter(r["type"] for r in tested)
    out = [
        "# Corpus benchmark, MutKt 0.6.1", "",
        "MutKt run on popular open-source Kotlin JVM and Android projects, with each project's own tests and no change to them.", "",
        "## Method", "",
        "- Repos: public Kotlin projects on GitHub, chosen for popularity and for a Gradle module with its own JUnit tests.",
        "- Tested: MutKt ran on one module of the repo (PASS: finished, FAIL: the run stopped, cause in the table). "
        "A repo that was not run is listed under skipped, with the reason.",
        "- Harness: tools/e2e/run.sh with a corpus file (see Reproduction); MutKt built from the working tree, "
        "one module and one or more packages per repo (targetClasses).",
        "- Score: (Killed + Timeout) / (mutants - Error); NoCoverage counts against it.",
        "- Minutes: wall time of the run, dependency download and build included, as noted in the run log (STATE.md).",
        "", hand.get("Setup", TODO), "",
        "## Summary", "",
        f"Repos tested (MutKt ran): {len(tested)} ({len(by['PASS'])} PASS, {len(by['FAIL'])} FAIL)", "",
        "Types tested: " + ", ".join(f"{t} {n}" for t, n in types.most_common()), "",
        f"Repos with a mutation report: {len(ran)}", "",
        f"Skipped: {len(by['SKIP'])}", "",
        "## Results", "", *tested_table(tested), "",
        "### Runs that did not finish", "",
        *table(["Repo", "Type", "Cause"], [[r["name"], r["type"], cell(short(r["notes"]))] for r in by["FAIL"]]), "",
        "### Skipped", "",
        *table(["Repo", "Type", "Reason"], [[r["name"], r["type"], cell(short(r["notes"]))] for r in by["SKIP"]]), "",
        "## Aggregates", "", *aggregates(ran), "",
        "### Generated-code noise before and after the 0.6.1 filters", "", hand.get("Noise", TODO), "",
        "## What the run found", "", hand.get("What the run found", TODO), "",
        "## Examples of test gaps", "", hand.get("Examples of test gaps", TODO), "",
        "## Limits", "", hand.get("Limits", TODO), "",
        "## Reproduction", "",
        "`tools/e2e/run.sh --corpus <corpus.json> <name>` runs one repo; the table above comes from "
        "`tools/e2e/benchmark_report.py` (see `tools/e2e/README.md`).", "",
    ]
    return "\n".join(out)


def main(argv):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--reports", required=True)
    p.add_argument("--corpus", required=True)
    p.add_argument("--state", required=True)
    p.add_argument("--findings", default=str(ROOT / "docs" / "benchmark-findings-0.6.1.md"))
    a = p.parse_args(argv)
    sys.stdout.write(build(a.reports, a.corpus, a.state, a.findings))


if __name__ == "__main__":
    main(sys.argv[1:])
