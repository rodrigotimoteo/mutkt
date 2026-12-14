"""JSON and XML side of tools/e2e/vs-pitest.sh. Run with python3 -I. Subcommands:
  entry <corpus> <name> <threads>   the repo's corpus entry with MutKt's thread count set to <threads>
  table <results dir> <name>...     per repo and tool: mutants by status, score, wall time and, from
                                    vs-pitest-audit.json, the low-value or generated mutants by cause in the audited sample
  sample <results dir> <name> <checkout> [N]
                                    N (default 20) random mutants per tool with their source line, seeded by the name
"""
import json
import os
import random
import sys
import xml.etree.ElementTree as ET
from collections import Counter

TOOLS = ["mutkt", "pitest"]
# Both reports on MutKt's status names; PITest's run, memory and non-viable failures are errors.
PIT_STATUS = {"KILLED": "Killed", "SURVIVED": "Survived", "NO_COVERAGE": "NoCoverage", "TIMED_OUT": "Timeout"}
COLUMNS = ["Killed", "Survived", "NoCoverage", "Timeout", "Error"]
SAMPLE = 20


def mutkt_mutants(path):
    with open(path, encoding="utf-8") as f:
        files = json.load(f)["files"]
    for key, file in files.items():
        source = file.get("source", "").splitlines()
        for m in file["mutants"]:
            status = "Error" if m["status"] == "RuntimeError" else m["status"]
            yield {"status": status, "file": key, "line": m["location"]["start"]["line"], "source": source,
                   "what": f"{m['mutatorName']}: {m.get('description', '')}", "where": m["id"].split(":", 1)[1]}


def pitest_mutants(path):
    for m in ET.parse(path).getroot():
        get = lambda tag: m.findtext(tag) or ""
        mutator = get("mutator").rsplit(".", 1)[-1]
        yield {"status": PIT_STATUS.get(m.get("status"), "Error"), "file": get("sourceFile"),
               "line": int(get("lineNumber")), "source": None, "what": f"{mutator}: {get('description')}",
               "where": f"{get('mutatedClass')}#{get('mutatedMethod')}{get('methodDescription')}",
               "at": f" @{get('indexes/index')}"}


def mutants(results, name, tool):
    path = os.path.join(results, name, f"{tool}.report")
    if not os.path.exists(path):
        return None
    return list((mutkt_mutants if tool == "mutkt" else pitest_mutants)(path))


def low_value(audit, name, tool, total):
    """Low-value or generated mutants of the audited sample; the verdicts name sample numbers, so they hold for these reports only."""
    found = audit.get(name, {}).get(tool)
    if found is None:
        return "not audited"
    kinds = ", ".join(f"{kind} {len(numbers)}" for kind, numbers in found.items())
    return f"{sum(map(len, found.values()))}/{min(SAMPLE, total)}" + (f" ({kinds})" if kinds else "")


def table(results, names):
    with open(os.path.join(os.path.dirname(__file__), "vs-pitest-audit.json"), encoding="utf-8") as f:
        audit = json.load(f)
    print("repo\ttool\tmutants\t" + "\t".join(COLUMNS) + "\tscore\tseconds\tload\tlow_value")
    for name in names:
        for tool in TOOLS:
            time_file = os.path.join(results, name, f"{tool}.time")
            if not os.path.exists(time_file):
                continue
            with open(time_file, encoding="utf-8") as f:
                _, seconds, status, load = f.read().rstrip("\n").split("\t")
            found = mutants(results, name, tool)
            if found is None:
                print(f"{name}\t{tool}\tfailed (exit {status}, {seconds}s)")
                continue
            counts = Counter(m["status"] for m in found)
            scorable = len(found) - counts["Error"]
            score = f"{(counts['Killed'] + counts['Timeout']) / scorable:.1%}" if scorable else "none"
            cells = "\t".join(str(counts[c]) for c in COLUMNS)
            print(f"{name}\t{tool}\t{len(found)}\t{cells}\t{score}\t{seconds}\t{load}\t{low_value(audit, name, tool, len(found))}")


def source_line(mutant, checkout, class_name):
    lines = mutant["source"]
    if lines is None:
        package = class_name.rsplit(".", 1)[0].replace(".", "/")
        found = [os.path.join(d, mutant["file"]) for d, _, files in os.walk(checkout) if mutant["file"] in files]
        found.sort(key=lambda p: not os.path.dirname(p).endswith(package))
        if not found:
            return "<source not found>"
        with open(found[0], encoding="utf-8", errors="replace") as f:
            lines = f.read().splitlines()
    n = mutant["line"]
    return lines[n - 1].strip() if 0 < n <= len(lines) else f"<no line {n}: file has {len(lines)}>"


def sample(results, name, checkout, size):
    for tool in TOOLS:
        found = mutants(results, name, tool)
        if found is None:
            continue
        found.sort(key=lambda m: (m["where"], m["line"], m["what"]))
        picked = random.Random(f"{name}:{tool}").sample(found, min(size, len(found)))
        print(f"== {name} {tool}: {len(picked)} of {len(found)}")
        for i, m in enumerate(picked, 1):
            print(f"{i}. {m['where']} L{m['line']} {m['what']}{m.get('at', '')} [{m['status']}]")
            print(f"     | {source_line(m, checkout, m['where'].split('#')[0])[:140]}")


def main(args):
    command = args[0] if args else ""
    if command == "entry" and len(args) == 4:
        with open(args[1], encoding="utf-8") as f:
            entry = next(e for e in json.load(f)["repos"] if e["name"] == args[2])
        entry["mutkt"]["threads"] = int(args[3])
        print(json.dumps(entry))
    elif command == "table" and len(args) >= 3:
        table(args[1], args[2:])
    elif command == "sample" and len(args) in (4, 5):
        sample(args[1], args[2], args[3], int(args[4]) if len(args) == 5 else SAMPLE)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
