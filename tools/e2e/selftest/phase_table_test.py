"""Test of phase_table.py. Run: python3 -I tools/e2e/selftest/phase_table_test.py"""
import contextlib
import importlib.util
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
E2E = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("phase_table", E2E / "phase_table.py")
phase_table = importlib.util.module_from_spec(spec)
spec.loader.exec_module(phase_table)

SET = {"schemaVersion": 1, "buckets": {"small": ["alpha"]}, "repeats": 3, "modes": ["warm"]}


def timings(mutation, wall=None, **phases):
    values = {c: 1.0 for c in phase_table.PHASES}
    values["mutation"] = mutation
    values.update(phases)
    values = {k: v for k, v in values.items() if v is not None}
    return {"schemaVersion": 1, "wallSeconds": mutation + 10 if wall is None else wall, "phases": values}


class PhaseTableTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        (self.root / "set.json").write_text(json.dumps(SET))

    def write(self, run, mutations, **phases):
        for n, mutation in enumerate(mutations, 1):
            path = self.root / run / "alpha" / f"warm-{n}.timings.json"
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps(timings(mutation, **phases)) if mutation is not None else "{not json")

    def run_table(self, *args):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = phase_table.main(["--set", str(self.root / "set.json"), *args])
        return code, out.getvalue(), err.getvalue()

    def test_median_and_noise_band_of_three_repeats(self):
        self.write("a", [10.0, 12.0, 11.0])
        code, out, err = self.run_table("--runs", str(self.root / "a"))
        self.assertEqual((0, ""), (code, err))
        row = next(line for line in out.splitlines() if line.startswith("| alpha | warm"))
        cells = [c.strip() for c in row.strip("|").split("|")]
        self.assertEqual("11.00 (18%)", cells[2 + phase_table.COLUMNS.index("mutation")])
        self.assertEqual("1.00 (0%)", cells[2 + phase_table.COLUMNS.index("staging")])
        self.assertEqual("21.00 (10%)", cells[-1])

    def test_baseline_marks_within_noise_faster_and_slower(self):
        self.write("base", [10.0, 12.0, 11.0], staging=5.0)
        self.write("new", [11.5, 11.5, 11.5], staging=1.0)
        code, out, _ = self.run_table("--runs", str(self.root / "new"), "--baseline", str(self.root / "base"))
        self.assertEqual(0, code)
        row = out.splitlines()[-1]
        cells = [c.strip() for c in row.strip("|").split("|")]
        self.assertEqual("+0.50 within noise", cells[2 + phase_table.COLUMNS.index("mutation")])
        self.assertEqual("-4.00 faster", cells[2 + phase_table.COLUMNS.index("staging")])
        self.write("slow", [20.0, 20.0, 20.0])
        _, out, _ = self.run_table("--runs", str(self.root / "slow"), "--baseline", str(self.root / "base"))
        self.assertIn("+9.00 slower", out)

    def test_subsecond_change_stays_within_the_floor(self):
        self.write("base", [1.0, 1.0, 1.0])
        self.write("new", [1.15, 1.15, 1.15])
        _, out, _ = self.run_table("--runs", str(self.root / "new"), "--baseline", str(self.root / "base"))
        self.assertIn("+0.15 within noise", out)

    def test_missing_phase_exits_1_and_names_the_file(self):
        self.write("a", [10.0, 10.0, 10.0], killConfirmation=None)
        code, out, err = self.run_table("--runs", str(self.root / "a"))
        self.assertEqual(1, code)
        self.assertIn("warm-2.timings.json: lacks killConfirmation", err)
        self.assertIn("n/a", out)

    def test_malformed_and_missing_files_exit_1(self):
        self.write("a", [10.0, None])
        code, _, err = self.run_table("--runs", str(self.root / "a"))
        self.assertEqual(1, code)
        self.assertIn("warm-2.timings.json: malformed", err)
        self.assertIn("warm-3.timings.json: missing", err)


if __name__ == "__main__":
    unittest.main()
