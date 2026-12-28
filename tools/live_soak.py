"""Finite, resumable Android TV batches. One worker per independently owned player.

A test adapter supplies an observe(case) function per player, using the same
telemetry for new runs and imported captures. No service credentials, URLs,
or device addresses belong in the case IDs. This module only writes test data.
Use a new output directory to compare builds. Touch STOP for a clean checkpoint.

    devices = {"direct": [guest.observe], "hk_relay": [paired.observe]}
    run_batch(plan, devices, "before")
    failed = retest_plan(plan, "before")
    if failed:
        run_batch(failed, devices, "after")
"""
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from dataclasses import asdict, dataclass
from pathlib import Path
from statistics import median
from threading import Lock
import csv
import json
import math
import os
import re

ROUTES = {"direct": "直連", "hk_relay": "香港中轉"}
PASS = "完整順播"
PENDING = "未完成"


def likely_window_slide(*, elapsed_ms, position_delta_ms, new_frames, segment_ms):
    """Live positions move with the playlist. Only classify continuous playback.

    The adapter must first exclude discontinuities, route changes and buffering.
    This diagnostic alone cannot establish whether pictures were repeated.
    """
    if not 0 < elapsed_ms <= 1000 or new_frames <= 0 or position_delta_ms >= -1500:
        return False
    if not 500 <= segment_ms <= 30000:
        return False
    movement = elapsed_ms - position_delta_ms
    units = round(movement / segment_ms)
    return 1 <= units <= 10 and abs(movement - units * segment_ms) <= max(100, .02 * movement)


@dataclass(frozen=True)
class Case:
    channel: int
    line: int
    route: str
    fingerprint: str
    title: str
    quality: str
    region: str
    seconds: int

    @property
    def key(self):
        return self.channel, self.line, self.route, self.fingerprint

    def __post_init__(self):
        if (self.route not in ROUTES or self.channel < 0 or self.line < 1
                or self.seconds < 60 or not re.fullmatch(r"[a-f0-9]{12,64}", self.fingerprint)):
            raise ValueError("Invalid test case")


@dataclass(frozen=True)
class Result:
    build: str
    at: str
    attempted: bool
    original_picture: bool
    first_ms: int | None
    played_ms: int
    frames: int
    stalled_ms: int
    black_ms: int
    max_gap_ms: int | None
    repeat_ms: int | None
    changed: bool
    complete: bool
    screen_progress: bool
    warnings: tuple = ()
    window_slides: int = 0

    def verdict(self, seconds):
        if not self.attempted:
            return "未試到指定路徑"
        if not self.original_picture or self.first_ms is None:
            return "由後備出畫" if self.first_ms is not None else "原路未出畫"
        if self.repeat_ms is not None:
            return "疑似倒播"
        if self.black_ms >= 3200:
            return "疑似黑畫面"
        if self.changed:
            return "播放中轉線"
        if self.stalled_ms > 1500 or (self.max_gap_ms or 0) >= 2500:
            return "播放停頓"
        if not self.complete or self.played_ms < seconds * 1000:
            return "觀察時間不足"
        if not self.screen_progress:
            return "畫面證據不足"
        if self.warnings:
            return "有錯誤或警告"
        return PASS


def _cell(value):
    if isinstance(value, str) and value.lstrip().startswith(("=", "+", "-", "@")):
        return "'" + value
    return value


def _write_csv(path, rows):
    tmp = path.with_suffix(".tmp")
    with tmp.open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.writer(handle)
        for row in rows:
            writer.writerow([_cell(x) for x in row])
    tmp.replace(path)


def _report(folder, plan, measured):
    summary = defaultdict(Counter)
    failures = defaultdict(list)
    startup = defaultdict(list)
    rows = [["地區", "頻道", "來源", "畫質", "指定路徑", "狀態", "測試版本", "測試時間 UTC",
             "目標秒數", "原路首畫秒數", "首畫後觀察秒數", "停頓秒數", "黑畫面秒數",
             "畫面最長間隔秒數", "疑似重播間距秒數", "輸出畫格", "錯誤分類", "疑似直播視窗平移次數"]]

    def sec(ms):
        return "" if ms is None else round(ms / 1000, 3)

    for case in plan:
        r = measured.get(case.key)
        status = r.verdict(case.seconds) if r else PENDING
        route = ROUTES[case.route]
        summary[route][status] += 1
        basic = [case.region, case.title, case.line, case.quality, route, status]
        if r is None:
            rows.append(basic + ["", "", case.seconds] + [""] * 9)
            continue
        if r.attempted and r.original_picture and r.first_ms is not None:
            startup[route].append(r.first_ms)
        rows.append(basic + [r.build, r.at, case.seconds, sec(r.first_ms) if r.attempted and r.original_picture else "",
                             sec(r.played_ms), sec(r.stalled_ms), sec(r.black_ms), sec(r.max_gap_ms),
                             sec(r.repeat_ms), r.frames, "、".join(r.warnings), r.window_slides])
        if status != PASS:
            failures[status, r.warnings[0] if r.warnings else "", route].append(f"{case.title} #{case.line}")

    groups = [["現象", "首項錯誤分類", "指定路徑", "數量", "頻道及來源"]]
    for key, lines in sorted(failures.items(), key=lambda x: (-len(x[1]), x[0])):
        groups.append([*key, len(lines), "、".join(lines)])
    _write_csv(folder / "逐線結果.csv", rows)
    _write_csv(folder / "異常分組.csv", groups)
    counts = {}
    for route, tally in summary.items():
        starts = sorted(startup[route])
        tested = sum(tally.values()) - tally[PENDING]
        counts[route] = dict(total=sum(tally.values()), tested=tested, attempted=tested-tally["未試到指定路徑"],
                             passed=tally[PASS], original_pictures=len(starts),
                             median_start_ms=median(starts) if starts else None,
                             p95_start_ms=starts[math.ceil(len(starts)*.95)-1] if starts else None,
                             outcomes=dict(tally))
    tmp = folder / "status.tmp"
    tmp.write_text(json.dumps(counts, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp.replace(folder / "status.json")
    return counts


def _read(plan, state, repair=False):
    wanted = {case.key: case.seconds for case in plan}
    results = {}
    if state.exists():
        with state.open("rb+" if repair else "rb") as stream:
            while raw := stream.readline():
                if not raw.endswith(b"\n"):
                    if repair:
                        stream.truncate(stream.tell() - len(raw))
                    break
                record = json.loads(raw)
                key = tuple(record["key"])
                if key in wanted and record.get("seconds") == wanted[key]:
                    results[key] = Result(**record["value"])
    return results


def retest_plan(plan, folder):
    """Select anomalies, unfinished cases, changed sources and changed durations."""
    plan = list(plan)
    measured = _read(plan, Path(folder) / "measurements.jsonl")
    return [case for case in plan if case.key not in measured
            or measured[case.key].verdict(case.seconds) != PASS]


def run_batch(plan, workers, folder, previous=None):
    """Run each case once. An unavailable player aborts its lane, never faking a failure.

    workers maps a requested route to a list of callables, one per isolated
    player. A callable returns Result or raises on a broken fixture. previous is
    a mapping keyed by Case.key, for verified captures from the same campaign.
    """
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    plan = list(plan)
    wanted = {c.key: c for c in plan}
    if not plan or len(wanted) != len(plan):
        raise ValueError("Empty or duplicate test plan")
    state = folder / "measurements.jsonl"
    measured = _read(plan, state, repair=True)
    lock = Lock()

    def save(case, result):
        if not isinstance(result, Result):
            raise TypeError("Missing test result")
        event = {"key": case.key, "seconds": case.seconds, "value": asdict(result)}
        with state.open("a", encoding="utf-8") as stream:
            stream.write(json.dumps(event, ensure_ascii=False, allow_nan=False) + "\n")
            stream.flush()
            os.fsync(stream.fileno())
        measured[case.key] = result

    for key, result in (previous or {}).items():
        if key in wanted and key not in measured:
            save(wanted[key], result)
    _report(folder, plan, measured)
    remaining = defaultdict(list)
    for case in plan:
        if case.key not in measured:
            remaining[case.route].append(case)

    def work(cases, observe):
        while True:
            with lock:
                if (folder / "STOP").exists():
                    return
                case = next(cases, None)
            if case is None:
                return
            result = observe(case)
            with lock:
                save(case, result)
                _report(folder, plan, measured)

    if any(not workers.get(route) for route in remaining):
        raise ValueError("No test player for a requested route")
    with ThreadPoolExecutor(max_workers=max(1, sum(len(p) for p in workers.values()))) as pool:
        jobs = []
        for route, cases in remaining.items():
            queue = iter(cases)
            jobs.extend(pool.submit(work, queue, observe) for observe in workers[route])
        for job in jobs:
            job.result()
    return _report(folder, plan, measured)
