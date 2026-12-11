import sys, time, subprocess
sys.path.insert(0, "/home/claude/bench")
import bench, bench2
from harness import prepare, Server
build, scenario = sys.argv[1], sys.argv[2]
for attempt in range(1, 15):
    wd=f"/home/claude/bench/stall-{build}"; prepare(build, wd)
    s=Server(wd); s.start()
    try:
        for c in bench.scene_commands(): s.cmd(c)
        for c in bench2.spawns(scenario): s.cmd(c)
        s.cmd("say spawned"); s.wait_for("spawned",300)
        for chunk in range(14):
            s.cmd("tick sprint 300")
            try:
                s.wait_for(bench.SPRINT, 25)
            except TimeoutError:
                print(f"attempt {attempt} chunk {chunk}: STALLED", flush=True)
                for i in range(3):
                    dump = subprocess.run(["jcmd", str(s.proc.pid), "Thread.print"], capture_output=True, text=True).stdout
                    block = dump.split('"Server thread"')[1].split('\n\n')[0]
                    open(f"/home/claude/bench/stall-dump-{build}-{i}.txt","w").write(block)
                    time.sleep(3)
                s.proc.kill(); sys.exit(0)
        print(f"attempt {attempt}: no stall", flush=True)
    finally:
        if s.proc.poll() is None: s.stop()
