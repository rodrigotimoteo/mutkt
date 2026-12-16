"""Test of perf-run.sh's syntax and dry run. Run: python3 -I tools/e2e/selftest/perf_run_test.py"""
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
E2E = Path(__file__).resolve().parent.parent
SCRIPT = E2E / "perf-run.sh"


def dry_run(set_file=None):
    env = {**os.environ, "PERF_DRY_RUN": "1"}
    if set_file:
        env["PERF_SET"] = str(set_file)
    result = subprocess.run([str(SCRIPT), "/nonexistent/out"], env=env, capture_output=True, text=True, check=True)
    return result.stdout.splitlines()


class PerfRunTest(unittest.TestCase):
    def test_syntax(self):
        subprocess.run(["bash", "-n", str(SCRIPT)], check=True)

    def test_tiny_set_plans_every_run_in_order(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "set.json"
            path.write_text(json.dumps({"schemaVersion": 1, "buckets": {"small": ["a"], "large": ["b"]}, "repeats": 2, "modes": ["cold", "warm"]}))
            self.assertEqual(
                ["a cold 1", "a warm 1", "a cold 2", "a warm 2", "b cold 1", "b warm 1", "b cold 2", "b warm 2"], dry_run(path)
            )

    def test_real_set_plans_72_runs_over_the_corpus_repos(self):
        lines = dry_run()
        self.assertEqual(72, len(lines))
        corpus = {e["name"] for e in json.loads((E2E / "perf" / "corpus.json").read_text())["repos"]}
        self.assertEqual(corpus, {line.split()[0] for line in lines})
        for name in corpus:
            self.assertTrue((E2E / "perf" / "expectations" / f"{name}.json").is_file(), name)


if __name__ == "__main__":
    unittest.main()
