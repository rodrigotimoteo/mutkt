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
SECTIONS = {
    "Runs that did not finish": "- beta: baseline red, the project's own tests fail too",
    "Setup": "- Machine: test",
    "Noise": "- noise line",
    "What the run found": "### False results\n\n- one line (MUTKT-1)",
    "Examples of test gaps": "- an example",
    "Limits": "- KMP only",
}


def findings(**changes):
    sections = {**SECTIONS, **changes}
    return "".join(f"## {title}\n\n{body}\n\n" for title, body in sections.items() if body is not None)


def mutant(operator, status):
    return {"id": f"{operator}:A#f()V:0", "mutatorName": operator, "status": status}


class BenchmarkReportTest(unittest.TestCase):
    def render(self, text):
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
            if text:
                findings_path.write_text(text)
            return benchmark_report.build(root / "reports", root / "corpus.json", root / "STATE.md", findings_path)

    def test_row_and_totals(self):
        page = self.render(findings())
        self.assertIn("| [alpha](https://github.com/x/alpha) | jvm-lib | :alpha | 4 | 2 | 1 | 1 | 0 | 0 | 50.0% | 1.5 | PASS |", page)
        self.assertTrue(page.split("## Summary\n\n")[1].startswith("Repos with a mutation report: 1\n\nRan but stopped before a report: 1 (causes in the table)\n\nSkipped: 1"))
        self.assertNotIn("| beta | android-lib | - |", page)
        self.assertIn("| null-returns | 4 | 1 | 25.0% | 100.0% |", page)

    def test_failure_cause_comes_from_the_findings_and_skip_reason_from_the_notes(self):
        page = self.render(findings())
        self.assertIn("| beta | android-lib | baseline red, the project's own tests fail too |", page)
        self.assertNotIn("8m 30s", page)
        self.assertIn("| gamma | jvm-app | tests are Groovy |", page)

    def test_findings_sections_are_copied(self):
        page = self.render(findings())
        self.assertIn("- one line (MUTKT-1)", page)
        self.assertIn("- KMP only", page)
        self.assertIn("- noise line", page)

    def test_a_missing_hand_written_section_fails_the_build(self):
        for title in SECTIONS:
            with self.subTest(title), self.assertRaises(SystemExit):
                self.render(findings(**{title: None}))

    def test_a_missing_findings_file_fails_the_build(self):
        with self.assertRaises(SystemExit):
            self.render(None)

    def test_minutes_of_a_run_noted_in_seconds_form(self):
        self.assertEqual(8.5, benchmark_report.minutes("baseline red, 8m 30s"))

    def test_queue_logs_and_several_report_dirs_with_the_class_read_from_the_repo_log(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for d in ("r1", "r2", "logs"):
                (root / d).mkdir()
            files = {"A.kt": {"mutants": [mutant("null-returns", s) for s in ("Killed", "Survived")]}}
            (root / "r2" / "alpha.json").write_text(json.dumps({"files": files}))
            corpus = {"repos": [{"name": n, "type": "jvm-lib", "module": ":m"} for n in ("alpha", "beta", "gamma")]}
            (root / "corpus.json").write_text(json.dumps(corpus))
            (root / "q1.log").write_text("alpha status=PASS rc=0 minutes=4 report=yes reason=\n"
                                         "beta status=FAIL rc=1 minutes=0 report=no reason=:m:mutkt failed (log: x\n")
            (root / "q2.log").write_text("gamma status=FAIL rc=124 minutes=45 report=no reason=timeout after 2700 s\n")
            (root / "logs" / "beta.log").write_text("> MutKt requires Android Gradle plugin 8.4 or later, but this build uses 8.2.0")
            (root / "findings.md").write_text(findings(**{"Runs that did not finish": "- a note on the classes"}))
            page = benchmark_report.build([root / "r1", root / "r2"], root / "corpus.json", None, root / "findings.md",
                                          [root / "q1.log", root / "q2.log"], [root / "logs"], "0.7.0")
        self.assertIn("# Corpus benchmark, MutKt 0.7.0", page)
        self.assertIn("| alpha | jvm-lib | :m | 2 | 1 | 1 | 0 | 0 | 0 | 50.0% | 4.0 | PASS |", page)
        self.assertIn("| Android Gradle plugin below 8.4 refused | 1 | 50.0% |", page)
        self.assertIn("| Outer time limit of the runner | 1 | 50.0% |", page)
        self.assertIn("| beta | jvm-lib | Android Gradle plugin below 8.4 refused |", page)

    def test_a_placeholder_in_the_findings_fails_the_build(self):
        with self.assertRaises(SystemExit):
            self.render(findings(Noise="- [[count]]"))

    def test_a_stopped_run_without_a_cause_fails_the_build(self):
        with self.assertRaises(SystemExit):
            self.render(findings(**{"Runs that did not finish": "- other: a cause for another repo"}))


if __name__ == "__main__":
    unittest.main()
