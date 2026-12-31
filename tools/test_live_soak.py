import csv
from dataclasses import replace
import json
from pathlib import Path
import tempfile
import threading
import unittest

from live_soak import Case, PASS, Result, likely_window_slide, retest_plan, run_batch


class SoakTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.out = Path(directory.name)
        self.case = Case(7, 1, "direct", "a" * 16, "=test", "HD", "HK", 60)
        self.good = Result("build1", "2026-12-28T00:00:00Z", True, True, 500, 60000,
                           1490, 0, 0, 750, None, False, True, True)

    def test_rejects_wrong_path_stalls_black_replays_and_missing_telemetry(self):
        for change in [
            dict(attempted=False), dict(original_picture=False), dict(changed=True),
            dict(first_ms=None), dict(black_ms=3200), dict(repeat_ms=5200),
            dict(stalled_ms=1501), dict(max_gap_ms=2500), dict(played_ms=59999),
            dict(complete=False), dict(screen_progress=False), dict(warnings=("502",))
        ]:
            with self.subTest(change=change):
                self.assertNotEqual(replace(self.good, **change).verdict(60), PASS)

    def test_paths_run_in_parallel_and_fallback_never_counts_towards_startup(self):
        gate = threading.Barrier(2)

        def observe(case):
            gate.wait(timeout=5)
            return replace(self.good, original_picture=case.route == "direct")

        plan = [self.case, replace(self.case, route="hk_relay")]
        report = run_batch(plan, {c.route: [observe] for c in plan}, self.out)
        self.assertEqual(1, report["直連"]["passed"])
        self.assertIsNone(report["香港中轉"]["median_start_ms"])
        self.assertEqual(0, report["香港中轉"]["passed"])
        with (self.out / "逐線結果.csv").open(encoding="utf-8-sig") as src:
            header, a, b = list(csv.reader(src))
        self.assertEqual(len(a), len(header))
        self.assertEqual("'=test", a[1])
        self.assertEqual("", b[9])

    def test_checkpoints_survive_interruption_and_reject_changed_sources(self):
        plan = [self.case, replace(self.case, line=2)]
        calls = []

        def observe(case):
            calls.append(case.line)
            if len(calls) == 1:
                (self.out / "STOP").touch()
            return self.good

        workers = {"direct": [observe]}
        self.assertEqual(1, run_batch(plan, workers, self.out)["直連"]["tested"])
        (self.out / "STOP").unlink()
        with (self.out / "measurements.jsonl").open("ab") as stream:
            stream.write(b'{"key":')
        self.assertEqual(2, run_batch(plan, workers, self.out)["直連"]["tested"])
        run_batch(plan, workers, self.out)
        self.assertEqual([1, 2], calls)
        run_batch([replace(self.case, fingerprint="b" * 16)], workers, self.out)
        self.assertEqual([1, 2, 1], calls)

    def test_success_cannot_replace_failed_attempt_on_an_unrelated_route(self):
        failed = replace(self.good, first_ms=None, original_picture=False, complete=False)
        report = run_batch([self.case], {}, self.out, {self.case.key: failed})
        self.assertEqual(0, report["直連"]["passed"])
        self.assertEqual(1, report["直連"]["tested"])

    def test_broken_adapter_is_pending_and_can_be_retried(self):
        def broken(_):
            raise ConnectionError("no player")
        with self.assertRaises(ConnectionError):
            run_batch([self.case], {"direct": [broken]}, self.out)
        status = json.loads((self.out / "status.json").read_text())
        self.assertEqual(0, status["直連"]["tested"])
        result = run_batch([self.case], {"direct": [lambda _: self.good]}, self.out)
        self.assertEqual(1, result["直連"]["passed"])

    def test_duplicate_work_is_rejected(self):
        with self.assertRaises(ValueError):
            run_batch([self.case, self.case], {}, self.out)

    def test_retest_expands_to_changed_sources_durations_or_missing_paths(self):
        hk = replace(self.case, route="hk_relay")
        broken = replace(self.good, attempted=False)
        stats = run_batch([self.case, hk], {}, self.out, {self.case.key: self.good, hk.key: broken})
        self.assertEqual(0, stats["香港中轉"]["attempted"])
        self.assertIsNone(stats["香港中轉"]["median_start_ms"])
        missing = replace(self.case, line=2)
        self.assertEqual([hk, missing], retest_plan([self.case, hk, missing], self.out))
        for changed in [replace(self.case, seconds=90), replace(self.case, fingerprint="b"*16)]:
            self.assertEqual([changed], retest_plan([changed], self.out))
        calls = []
        def longer(case):
            calls.append(case.seconds)
            return replace(self.good, played_ms=90000)
        long_plan = [replace(self.case, seconds=90)]
        run_batch(long_plan, {"direct": [longer]}, self.out)
        self.assertEqual([90], calls)
        self.assertEqual([], retest_plan(long_plan, self.out))

    def test_window_movement_is_distinct_from_repeated_frames(self):
        observation = dict(elapsed_ms=402, position_delta_ms=-18998, new_frames=20, segment_ms=9700)
        self.assertTrue(likely_window_slide(**observation))
        for change in [dict(new_frames=0), dict(elapsed_ms=1700), dict(position_delta_ms=-6800),
                       dict(position_delta_ms=402), dict(segment_ms=0)]:
            self.assertFalse(likely_window_slide(**{**observation, **change}))
        slide = replace(self.good, window_slides=5)
        self.assertEqual(PASS, slide.verdict(60))
        self.assertEqual("疑似倒播", replace(slide, repeat_ms=3500).verdict(60))

    def test_multiple_devices_share_a_queue_without_double_counting(self):
        plan = [replace(self.case, line=i) for i in range(1, 11)]
        calls = []

        def worker(case):
            calls.append(case.line)
            return self.good

        run_batch(plan, {"direct": [worker, worker]}, self.out)
        self.assertEqual(sorted(calls), list(range(1, 11)))
