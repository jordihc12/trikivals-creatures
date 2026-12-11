"""Pre-trait vs post-trait benchmark on a headless dedicated server.

Each run: fresh flat world (same seed) -> same scene -> spawn the scenario's creatures on a fixed grid ->
1200 warm-up ticks -> /tick sprint MEASURE_TICKS (ms per tick) -> entity counts.
Builds are alternated (pre, post, pre, post, ...) so machine noise hits both the same way.

Usage: python3 bench.py <reps> <scenario> [<scenario> ...]   -> appends to results.csv
"""
import csv
import os
import re
import sys
import time

sys.path.insert(0, "/home/claude/bench")
from harness import prepare, Server  # noqa: E402

NS = "trikivals-creatures"
WARMUP_TICKS = 1200
MEASURE_TICKS = 6000
RESULTS = "/home/claude/bench/results.csv"

GROUND = -61  # top block of the flat world (grass); creatures stand at -60


def scene_commands():
    """Three areas: Palgaster pen (NW), Pejelagarto pen with a pond (NE), DracoPez aquarium (S)."""
    c = [
        "gamerule spawn_mobs false",
        "gamerule advance_time false",
        "gamerule advance_weather false",
        "time set noon",
        "weather clear",
        "forceload add -48 -48 47 47",
        # Palgaster pen: x -40..-2, z -40..-2, barrier walls 4 high
        "fill -41 -60 -41 -1 -57 -1 minecraft:barrier hollow",
        "fill -40 -60 -40 -2 -57 -2 minecraft:air",
        # Pejelagarto pen: x 2..40, z -40..-2, pond in the south half (z -20..-2), 3 deep
        "fill 1 -60 -41 41 -57 -1 minecraft:barrier hollow",
        "fill 2 -60 -40 40 -57 -2 minecraft:air",
        "fill 2 -63 -20 40 -61 -2 minecraft:water",
        # DracoPez aquarium: x -40..40, z 2..40, water y -63..-55 inside a glass box
        "fill -41 -64 1 41 -54 41 minecraft:glass hollow",
        "fill -40 -63 2 40 -55 40 minecraft:water",
    ]
    return c


def grid(x0, x1, z0, z1, step, count):
    pts = []
    x = x0
    while x <= x1:
        z = z0
        while z <= z1:
            pts.append((x, z))
            z += step
        x += step
    assert len(pts) >= count, (len(pts), count)
    return pts[:count]


def spawns(kind, count):
    if count == 0:
        return []
    if kind == "palgaster":
        return [f"summon {NS}:palgaster {x} -60 {z}" for x, z in grid(-39, -3, -39, -3, 2, count)]
    if kind == "pejelagarto":  # on the land half of its pen
        return [f"summon {NS}:pejelagarto {x} -60 {z}" for x, z in grid(3, 39, -39, -22, 1, count)]
    if kind == "dracopez":     # mid-water
        return [f"summon {NS}:dracopez {x} -59 {z}" for x, z in grid(-39, 39, 3, 39, 2, count)]
    raise ValueError(kind)


SCENARIOS = {
    "empty": {},
    "palgaster300": {"palgaster": 300},
    "pejelagarto300": {"pejelagarto": 300},
    "dracopez300": {"dracopez": 300},
    "mixed": {"palgaster": 100, "pejelagarto": 100, "dracopez": 100},
}

SPRINT = r"Sprint completed with ([\d.,]+) ticks per second, or ([\d.,]+) ms per tick"


def num(text):
    return float(text.replace(",", ""))


def run_once(build, scenario, rep, extra_jvm=()):
    wd = f"/home/claude/bench/run-{build}"
    prepare(build, wd)  # fresh copy, fresh world
    s = Server(wd, extra_jvm=extra_jvm)
    t0 = time.time()
    s.start()
    startup = time.time() - t0
    try:
        for c in scene_commands():
            s.cmd(c)
        s.cmd("say scene-ready")
        s.wait_for(r"scene-ready", 120)
        n = 0
        for kind, count in SCENARIOS[scenario].items():
            for c in spawns(kind, count):
                s.cmd(c)
                n += 1
        s.cmd("say spawned")
        s.wait_for(r"spawned", 300)

        s.cmd(f"tick sprint {WARMUP_TICKS}")
        s.wait_for(SPRINT, 1800)
        s.cmd(f"tick sprint {MEASURE_TICKS}")
        m = s.wait_for(SPRINT, 3600)
        mspt = num(m.group(2))
        tps = num(m.group(1))

        counts = {}
        for kind in ("palgaster", "pejelagarto", "dracopez"):
            s.cmd(f"execute if entity @e[type={NS}:{kind}]")
            m2 = s.wait_for(r"Test (?:passed\. Count: (\d+)|failed)", 60)
            counts[kind] = int(m2.group(1)) if m2.group(1) else 0
    finally:
        s.stop()

    row = dict(build=build, scenario=scenario, rep=rep, mspt=mspt, tps=tps, startup_s=round(startup, 1),
               palgaster=counts["palgaster"], pejelagarto=counts["pejelagarto"], dracopez=counts["dracopez"],
               time=time.strftime("%H:%M:%S"))
    new = not os.path.exists(RESULTS)
    with open(RESULTS, "a", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(row))
        if new:
            w.writeheader()
        w.writerow(row)
    print(row, flush=True)
    return row


if __name__ == "__main__":
    reps = int(sys.argv[1])
    scenarios = sys.argv[2:]
    for rep in range(1, reps + 1):
        for scenario in scenarios:
            order = ("pre", "post") if rep % 2 else ("post", "pre")
            for build in order:
                run_once(build, scenario, rep)
