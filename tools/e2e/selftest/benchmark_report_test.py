"""Test of benchmark_report.py on a tiny corpus. Run: python3 -I tools/e2e/selftest/benchmark_report_test.py"""
import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("benchmark_report", HERE.parent / "benchmark_report.py")
benchmark_report = importlib.util.module_from_spec(spec)
spec.loader.exec_module(benchmark_report)

STATE = """# State

## Results
| repo | type | runs | mutants | score | verdict | notes |
|---|---|---|---|---|---|---|
| alpha | jvm-lib | PASS | 4 | 50% | | :alpha, 1.5 min; {"Killed":2} |
| beta | android-lib | FAIL | | | | baseline red, own tests fail too, 8m 30s |
| gamma | jvm-app | SKIP | | | | tests are Groovy |

## Findings
| not | a | row |
"""
FINDINGS = "## What the run found\n\n### False results\n\n- one line (MUTKT-1)\n\n## Limits\n\n- KMP only\n"


def mutant(operator, status):
    return {"id": f"{operator}:A#f()V:0", "mutatorName": operator, "status": status}


class BenchmarkReportTest(unittest.TestCase):
    def render(self, findings):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "reports").mkdir()
            statuses = ["Killed", "Killed", "Survived", "NoCoverage"]
            files = {"A.kt": {"mutants": [mutant("null-returns", s) for s in statuses]}}
            (root / "reports" / "alpha.json").write_text(json.dumps({"files": files}))
            corpus = {"repos": [{"name": "alpha", "url": "https://github.com/x/alpha", "type": "jvm-lib", "module": ":alpha"}]}
            (root / "corpus.json").write_text(json.dumps(corpus))
            (root / "STATE.md").write_text(STATE)
            findings_path = root / "findings.md"
            if findings:
                findings_path.write_text(findings)
            return benchmark_report.build(root / "reports", root / "corpus.json", root / "STATE.md", findings_path)

    def test_row_and_totals(self):
        page = self.render(FINDINGS)
        self.assertIn("| [alpha](https://github.com/x/alpha) | jvm-lib | :alpha | 4 | 2 | 1 | 1 | 0 | 0 | 50.0% | 1.5 | PASS |", page)
        self.assertIn("Repos tested (MutKt ran): 2 (1 PASS, 1 FAIL)", page)
        self.assertIn("Repos with a mutation report: 1", page)
        self.assertIn("| null-returns | 4 | 1 | 25.0% | 100.0% |", page)

    def test_failure_cause_and_skip_reason_and_minutes_in_seconds_form(self):
        page = self.render(FINDINGS)
        self.assertIn("| beta | android-lib | baseline red, own tests fail too, 8m 30s |", page)
        self.assertIn("| gamma | jvm-app | tests are Groovy |", page)

    def test_findings_sections_are_copied_or_marked_missing(self):
        page = self.render(FINDINGS)
        self.assertIn("- one line (MUTKT-1)", page)
        self.assertIn("- KMP only", page)
        self.assertIn("_To be written._", self.render(None))


if __name__ == "__main__":
    unittest.main()
