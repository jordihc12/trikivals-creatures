"""Round 2: only the two fixes (Pejelagarto targeting, TraitContainer.controllingPassenger).

Builds: pre-old / pre-fix / post-old / post-fix (old = jars from round 1, fix = jars with the changes).
Scenarios (same scene as round 1):
  plains300      300 plains Pejelagartos (can never attack)
  jungle300      300 wild jungle Pejelagartos, nothing to attack but each other (they skip Pejelagartos)
  jungle_prey    100 wild jungle Pejelagartos + 30 tough cows (2000 health) they keep chasing and biting
  mounts         150 Palgasters + 150 DracoPez (TraitContainer fix only: post-old vs post-fix)
Per run: fresh world, WARMUP ticks, then /tick sprint MEASURE ticks.

Usage: python3 bench2.py <reps> <scenario>:<build,build,...> [...]
"""
import csv
import os
import sys
import time

sys.path.insert(0, "/home/claude/bench")
import bench  # noqa: E402
from harness import prepare, Server  # noqa: E402

NS = bench.NS
RESULTS = os.environ.get("BENCH_RESULTS", "/home/claude/bench/results2.csv")
FINAL_MODE = os.environ.get("BENCH_FINAL") == "1"   # round 1 settings for every scenario
TICKS = {  # (warm-up, measured)
    "plains300": (300, 1500),
    "jungle300": (300, 1500),
    "jungle_prey": (600, 3000),
    "mounts": (1200, 6000),
}
# Final benchmark: every scenario with round 1's settings
FINAL = ["empty", "palgaster300", "pejelagarto300", "dracopez300", "mixed", "jungle300", "jungle_prey"]
COW = '{Health:2000f,attributes:[{id:"minecraft:max_health",base:2000d}]}'


def spawns(scenario):
    land = lambda n, step=1: bench.grid(3, 39, -39, -22, step, n)  # Pejelagarto pen, land half
    if scenario == "plains300":
        return [f"summon {NS}:pejelagarto {x} -60 {z}" for x, z in land(300)]
    if scenario == "jungle300":
        return [f"summon {NS}:pejelagarto {x} -60 {z} {{Variant:1}}" for x, z in land(300)]
    if scenario == "jungle_prey":
        return ([f"summon {NS}:pejelagarto {x} -60 {z} {{Variant:1}}" for x, z in land(100, 2)]
                + [f"summon minecraft:cow {x + 0.5} -60 {z + 0.5} {COW}" for x, z in bench.grid(4, 38, -38, -23, 3, 30)])
    if scenario == "mounts":
        return bench.spawns("palgaster", 150) + bench.spawns("dracopez", 150)
    if scenario in bench.SCENARIOS:  # round 1 scenarios
        return [c for kind, n in bench.SCENARIOS[scenario].items() for c in bench.spawns(kind, n)]
    raise ValueError(scenario)


def count(s, selector):
    s.cmd(f"execute if entity {selector}")
    m = s.wait_for(r"Test (?:passed\. Count: (\d+)|failed)", 60)
    return int(m.group(1)) if m.group(1) else 0


def run_once(build, scenario, rep):
    warmup, measure = (1200, 6000) if FINAL_MODE else TICKS[scenario]
    wd = f"/home/claude/bench/run2-{build}"
    prepare(build, wd)
    s = Server(wd)
    s.start()
    try:
        for c in bench.scene_commands():
            s.cmd(c)
        for c in spawns(scenario):
            s.cmd(c)
        s.cmd("say spawned")
        s.wait_for("spawned", 300)
        # Measured in 300-tick chunks; a chunk that takes over 90 s means the server froze (see the pre-trait
        # PejelagartoMoveControl speed bug): the run is recorded as stalled instead of hanging
        mspt, stalled = None, False
        try:
            for ticks, keep in ((warmup, False), (measure, True)):
                total = 0.0
                for _ in range(ticks // 300):
                    s.cmd("tick sprint 300")
                    total += bench.num(s.wait_for(bench.SPRINT, 90).group(2))
                if keep:
                    mspt = round(total / (ticks // 300), 2)
        except TimeoutError:
            stalled = True
            s.proc.kill()
            row = dict(build=build, scenario=scenario, rep=rep, mspt="STALL", measured_ticks=measure,
                       pejelagartos="", jungle="", cows="", cows_hurt="", palgasters="", time=time.strftime("%H:%M:%S"))
            write(row)
            return
        pej = count(s, f"@e[type={NS}:pejelagarto]")
        jungle = count(s, f"@e[type={NS}:pejelagarto,nbt={{Variant:1}}]")
        cows = count(s, "@e[type=minecraft:cow]")
        hurt_cows = count(s, "@e[type=minecraft:cow,nbt=!{Health:2000.0f}]")
        others = count(s, f"@e[type=#minecraft:can_float_while_ridden]")  # Palgasters (tag) for sanity
    finally:
        if s.proc.poll() is None:
            s.stop()
    row = dict(build=build, scenario=scenario, rep=rep, mspt=mspt, measured_ticks=measure,
               pejelagartos=pej, jungle=jungle, cows=cows, cows_hurt=hurt_cows, palgasters=others,
               time=time.strftime("%H:%M:%S"))
    write(row)


def write(row):
    new = not os.path.exists(RESULTS)
    with open(RESULTS, "a", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(row))
        if new:
            w.writeheader()
        w.writerow(row)
    print(row, flush=True)


if __name__ == "__main__":
    reps = int(sys.argv[1])
    plan = [(arg.split(":")[0], arg.split(":")[1].split(",")) for arg in sys.argv[2:]]
    for rep in range(1, reps + 1):
        for scenario, builds in plan:
            order = builds if rep % 2 else list(reversed(builds))
            for build in order:
                run_once(build, scenario, rep)
