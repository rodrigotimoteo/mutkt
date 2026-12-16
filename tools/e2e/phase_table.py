"""Prints the per-phase medians and noise bands of a performance run (tools/e2e/perf-run.sh) as markdown.

Usage: python3 -I tools/e2e/phase_table.py --runs <out dir> [--set tools/e2e/perf/set.json] [--baseline <out dir>]
Reads <dir>/<name>/<mode>-<n>.timings.json for every repo, mode and repeat of the set. Noise band = (max - min) / median
over the repeats. With --baseline, a second table gives each median's change against the baseline's, `within noise` when
|change| <= the baseline's range (at least 0.2 s), else `faster` or `slower`.
Exits 1 when a file is missing, malformed or lacks a phase; the table is still printed, with `n/a` for what is unknown.
"""
import argparse
import json
import statistics
import sys
from pathlib import Path

sys.dont_write_bytecode = True
PHASES = ["staging", "generate", "instrument", "baseline", "toFirstMutant", "mutation", "killConfirmation", "reportWrite"]
COLUMNS = PHASES + ["wallSeconds"]
FLOOR_SECONDS = 0.2


def read_timings(path):
    """The column values of one timings file, or a problem text."""
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return None, f"{path}: missing"
    except (OSError, ValueError) as error:
        return None, f"{path}: malformed ({error})"
    phases = data.get("phases") if isinstance(data, dict) else None
    if not isinstance(phases, dict):
        return None, f"{path}: malformed (no phases object)"
    values = {c: phases.get(c) for c in PHASES}
    values["wallSeconds"] = data.get("wallSeconds")
    absent = [c for c, v in values.items() if isinstance(v, bool) or not isinstance(v, (int, float))]
    return values, [f"{path}: lacks {c}" for c in absent]


def collect(runs, spec):
    """({(name, mode): {column: [values]}}, problems) for every repo and mode of the set."""
    groups, problems = {}, []
    for names in spec["buckets"].values():
        for name in names:
            for mode in spec["modes"]:
                columns = {c: [] for c in COLUMNS}
                for n in range(1, spec["repeats"] + 1):
                    values, found = read_timings(Path(runs) / name / f"{mode}-{n}.timings.json")
                    if values is None:
                        problems.append(found)
                        continue
                    problems.extend(found)
                    for c, v in values.items():
                        if isinstance(v, (int, float)) and not isinstance(v, bool):
                            columns[c].append(float(v))
                groups[(name, mode)] = columns
    return groups, problems


def stats(values):
    """(median, range) or None."""
    return (statistics.median(values), max(values) - min(values)) if values else None


def cell(values):
    s = stats(values)
    if s is None:
        return "n/a"
    median, spread = s
    band = spread / median * 100 if median > 0 else 0.0
    return f"{median:.2f} ({band:.0f}%)"


def change(new, base):
    s, b = stats(new), stats(base)
    if s is None or b is None:
        return "n/a"
    delta = s[0] - b[0]
    mark = "within noise" if abs(delta) <= max(FLOOR_SECONDS, b[1]) else ("faster" if delta < 0 else "slower")
    return f"{delta:+.2f} {mark}"


def table(spec, groups, base_groups=None):
    lines = []
    for bucket, names in spec["buckets"].items():
        lines += ["", f"### {bucket}", "", "| repo | mode | " + " | ".join(COLUMNS) + " |", "|---|---|" + "---|" * len(COLUMNS)]
        for name in names:
            for mode in spec["modes"]:
                key = (name, mode)
                cells = [cell(groups[key][c]) if base_groups is None else change(groups[key][c], base_groups[key][c]) for c in COLUMNS]
                lines.append(f"| {name} | {mode} | " + " | ".join(cells) + " |")
    return lines


def main(args):
    parser = argparse.ArgumentParser(prog="phase_table.py")
    parser.add_argument("--runs", required=True)
    parser.add_argument("--set", default=str(Path(__file__).resolve().parent / "perf" / "set.json"))
    parser.add_argument("--baseline")
    options = parser.parse_args(args)
    spec = json.loads(Path(options.set).read_text(encoding="utf-8"))
    groups, problems = collect(options.runs, spec)
    out = ["## Median seconds per phase (noise band: (max - min) / median)"] + table(spec, groups)
    if options.baseline:
        base_groups, base_problems = collect(options.baseline, spec)
        problems += base_problems
        out += ["", "## Change of the median against the baseline, in seconds"] + table(spec, groups, base_groups)
    print("\n".join(out))
    for problem in problems:
        print(problem, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
