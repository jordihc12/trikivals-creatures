"""One profiled run per build (mixed scenario): JFR recording of the measured sprint only.

Writes /home/claude/bench/prof-<build>.jfr and prints a breakdown:
- share of CPU samples on the server thread spent inside the mod's code (any frame com.jordi...),
- top self-time methods, top mod methods (inclusive),
- allocation rate (bytes allocated during the recording / ticks).
"""
import collections
import re
import subprocess
import sys
import time

sys.path.insert(0, "/home/claude/bench")
import bench  # noqa: E402
from harness import prepare, Server  # noqa: E402

SCENARIO = sys.argv[1] if len(sys.argv) > 1 else "mixed"


def jcmd(pid, *args):
    return subprocess.run(["jcmd", str(pid), *args], capture_output=True, text=True).stdout


def profiled_run(build):
    wd = f"/home/claude/bench/prof-run-{build}"
    prepare(build, wd)
    s = Server(wd)
    s.start()
    out = f"/home/claude/bench/prof-{build}-{SCENARIO}.jfr"
    try:
        for c in bench.scene_commands():
            s.cmd(c)
        for kind, count in bench.SCENARIOS[SCENARIO].items():
            for c in bench.spawns(kind, count):
                s.cmd(c)
        s.cmd("say spawned")
        s.wait_for("spawned", 300)
        s.cmd(f"tick sprint {bench.WARMUP_TICKS}")
        s.wait_for(bench.SPRINT, 1800)
        jcmd(s.proc.pid, "JFR.start", "name=bench", "settings=profile")
        s.cmd(f"tick sprint {bench.MEASURE_TICKS}")
        m = s.wait_for(bench.SPRINT, 3600)
        jcmd(s.proc.pid, "JFR.stop", "name=bench", f"filename={out}")
        time.sleep(2)
    finally:
        s.stop()
    return out, bench.num(m.group(2))


FRAME = re.compile(r"^\s+([\w$.<>/]+)\(")


def stacks(jfr_file):
    """Yield (thread, [frames top->bottom]) for each execution sample."""
    text = subprocess.run(["jfr", "print", "--events", "jdk.ExecutionSample", "--stack-depth", "256", jfr_file],
                          capture_output=True, text=True).stdout
    for block in text.split("jdk.ExecutionSample")[1:]:
        thread = re.search(r'sampledThread = "([^"]+)"', block)
        frames = [m.group(1) for line in block.splitlines() if (m := FRAME.match(line))]
        yield (thread.group(1) if thread else "?"), frames


def allocated_bytes(jfr_file):
    text = subprocess.run(["jfr", "print", "--events", "jdk.ObjectAllocationSample", jfr_file],
                          capture_output=True, text=True).stdout
    return sum(int(x.replace(",", "")) for x in re.findall(r"weight = ([\d,.]+) bytes", text)) + \
        sum(float(x.replace(",", "")) * 1024 for x in re.findall(r"weight = ([\d,.]+) kB", text)) + \
        sum(float(x.replace(",", "")) * 1024 ** 2 for x in re.findall(r"weight = ([\d,.]+) MB", text))


def report(build, jfr_file, mspt):
    total = 0
    mod = 0
    self_time = collections.Counter()
    mod_inclusive = collections.Counter()
    for thread, frames in stacks(jfr_file):
        if thread != "Server thread" or not frames:
            continue
        total += 1
        self_time[frames[0]] += 1
        mod_frames = {f.rsplit(".", 1)[0] + "." + f.rsplit(".", 1)[1] for f in frames if f.startswith("com.jordi")}
        if mod_frames:
            mod += 1
        for f in mod_frames:
            mod_inclusive[f] += 1
    alloc = allocated_bytes(jfr_file)
    print(f"\n===== {build} ({SCENARIO}): {mspt} ms/tick, {total} server-thread samples")
    print(f"samples with mod code on the stack: {mod} ({100 * mod / max(total, 1):.1f}%)")
    print(f"allocated during the recording: {alloc / 1024 ** 2:.0f} MB "
          f"(~{alloc / bench.MEASURE_TICKS / 1024:.0f} kB per tick)")
    print("top self time:")
    for f, n in self_time.most_common(12):
        print(f"  {100 * n / total:5.1f}%  {f}")
    print("top mod methods (inclusive):")
    for f, n in mod_inclusive.most_common(15):
        print(f"  {100 * n / total:5.1f}%  {f}")


if __name__ == "__main__":
    for build in ("pre", "post"):
        f, mspt = profiled_run(build)
        report(build, f, mspt)
