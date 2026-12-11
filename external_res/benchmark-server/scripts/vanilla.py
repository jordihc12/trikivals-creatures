import sys, time, csv, os
sys.path.insert(0, "/home/claude/bench")
import bench
from harness import prepare, Server
RESULTS="/home/claude/bench/results_vanilla.csv"
SC = {  # name: (entity, area)
  "cow300": ("minecraft:cow", "pen"), "horse300": ("minecraft:horse", "pen"),
  "axolotl300": ("minecraft:axolotl", "pond"),
  "cod300": ("minecraft:cod", "aquarium"), "tropical_fish300": ("minecraft:tropical_fish", "aquarium"),
}
def spots(area, n):
    if area == "pen": return [(x, -60, z) for x, z in bench.grid(-39, -3, -39, -3, 2, n)]
    if area == "pond": return [(x, -60, z) for x, z in bench.grid(3, 39, -39, -22, 1, n)]  # same land grid as the Pejelagartos, pond next to it
    return [(x, -59, z) for x, z in bench.grid(-39, 39, 3, 39, 2, n)]
for rep in (1, 2):
    for name, (etype, area) in SC.items():
        wd="/home/claude/bench/run-vanilla"; prepare("post-fix", wd)
        s=Server(wd); s.start()
        try:
            for c in bench.scene_commands(): s.cmd(c)
            for x,y,z in spots(area, 300): s.cmd(f"summon {etype} {x} {y} {z} {{PersistenceRequired:1b}}")
            s.cmd("say spawned"); s.wait_for("spawned",300)
            s.cmd("tick sprint 1200"); s.wait_for(bench.SPRINT,1800)
            s.cmd("tick sprint 6000"); m=s.wait_for(bench.SPRINT,3600)
            s.cmd(f"execute if entity @e[type={etype}]"); c=s.wait_for(r"Test (?:passed\. Count: (\d+)|failed)",60)
        finally:
            s.stop()
        row=dict(scenario=name, rep=rep, mspt=bench.num(m.group(2)), alive=c.group(1) or 0)
        new=not os.path.exists(RESULTS)
        with open(RESULTS,"a",newline="") as f:
            w=csv.DictWriter(f, fieldnames=list(row)); new and w.writeheader(); w.writerow(row)
        print(row, flush=True)
