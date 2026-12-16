"""Test of benchmark_queue.py and of the files and log line of queue.sh. Run: python3 -I tools/e2e/selftest/benchmark_queue_test.py"""
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
E2E = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("benchmark_queue", E2E / "benchmark_queue.py")
benchmark_queue = importlib.util.module_from_spec(spec)
spec.loader.exec_module(benchmark_queue)

# Stands in for run.sh: publishing does nothing; a repo named with-* writes a report and timings, stale-* writes none.
FAKE_RUN = """#!/usr/bin/env bash
[[ $MUTKT_E2E_PUBLISH == only ]] && exit 0
name=${@: -1}
dir=$MUTKT_E2E_CACHE/repos/$name/build/reports/mutkt
mkdir -p "$dir"
if [[ $name == with-* ]]; then echo '{"files":{}}' >"$dir/mutation-report.json"; echo '{"schemaVersion":1}' >"$dir/timings.json"; fi
"""


class QueueRowsTest(unittest.TestCase):
    def rows(self, text):
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp) / "queue.log"
            log.write_text(text)
            return benchmark_queue.queue_rows([log], [])

    def test_a_line_with_seconds_parses(self):
        rows = self.rows("alpha status=PASS rc=0 minutes=4 seconds=275 report=yes reason=\n")
        self.assertEqual([("alpha", "PASS", 4.0)], [(r["name"], r["status"], r["minutes"]) for r in rows])

    def test_a_line_without_seconds_parses(self):
        rows = self.rows("beta status=FAIL rc=124 minutes=45 report=no reason=timeout after 2700 s\n")
        self.assertEqual([("beta", "FAIL", 45.0, "timeout after 2700 s")], [(r["name"], r["status"], r["minutes"], r["notes"]) for r in rows])


class QueueScriptTest(unittest.TestCase):
    def test_timings_are_copied_when_written_and_the_line_has_seconds(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "e2e").mkdir()
            shutil.copy(E2E / "queue.sh", root / "e2e" / "queue.sh")
            (root / "e2e" / "run.sh").write_text(FAKE_RUN)
            (root / "e2e" / "run.sh").chmod(0o755)
            # A previous run left a timings file in the checkout and in the reports directory.
            stale = root / "cache" / "repos" / "stale-one" / "build" / "reports" / "mutkt"
            stale.mkdir(parents=True)
            (stale / "timings.json").write_text("old")
            (root / "reports").mkdir()
            (root / "reports" / "stale-one.timings.json").write_text("old")
            env = {**os.environ, "MUTKT_E2E_CACHE": str(root / "cache"), "MUTKT_MIN_FREE_GB": "0"}
            subprocess.run(["bash", str(root / "e2e" / "queue.sh"), str(root / "corpus.json"), str(root / "reports"),
                            "with-timings", "stale-one"], env=env, check=True, capture_output=True, timeout=120)
            reports = root / "reports"
            self.assertEqual('{"schemaVersion":1}\n', (reports / "with-timings.timings.json").read_text())
            self.assertTrue((reports / "with-timings.json").exists())
            self.assertFalse((reports / "stale-one.timings.json").exists())
            self.assertFalse((stale / "timings.json").exists())
            log = (reports / "queue.log").read_text()
            self.assertRegex(log, re.compile(r"^with-timings status=PASS rc=0 minutes=0 seconds=\d+ report=yes reason=$", re.M))
            self.assertEqual(2, len(benchmark_queue.LINE.findall(log)))


if __name__ == "__main__":
    unittest.main()
