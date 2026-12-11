"""Run a Fabric dedicated server with one mod build and feed it console commands.

Usage (as a module): Server(build_dir).start(); s.cmd("..."); s.wait_for(regex); s.stop()
"""
import os
import queue
import re
import shutil
import subprocess
import threading
import time

BASE = "/home/claude/bench/base"
JARS = {
    "pre": "/home/claude/bench/jars/pre-old.jar",      # first round: before the targeting fix
    "post": "/home/claude/bench/jars/post-old.jar",
    "pre-old": "/home/claude/bench/jars/pre-old.jar",
    "post-old": "/home/claude/bench/jars/post-old.jar",
    "pre-fix": "/home/claude/bench/jars/pre-fix.jar",   # targeting fix (+ TraitContainer fix in post)
    "post-fix": "/home/claude/bench/jars/post-fix.jar",
    "pre-final": "/home/claude/bench/jars/pre-final.jar",
    "post-hooks": "/home/claude/bench/jars/post-hooks.jar",  # per-hook lists + DespawnTrait  # targeting fix + swim-speed cap
}
LAUNCHER = "fabric-server-mc.1.21.11-loader.0.18.2-launcher.1.1.2.jar"

PROPERTIES = {
    "online-mode": "false",            # no player ever joins; avoids session-server lookups (offline workspace)
    "pause-when-empty-seconds": "0",   # never pause the empty server
    "level-type": "minecraft\\:flat",
    "level-seed": "20261203",
    "generate-structures": "false",
    "spawn-protection": "0",
    "view-distance": "6",
    "simulation-distance": "6",
    "difficulty": "easy",
    "enable-status": "false",
    "sync-chunk-writes": "false",
    "max-tick-time": "-1",             # sprints can take long: never kill the server for a slow tick
}


def prepare(build, workdir, fresh_world=True):
    """Copy the base server into workdir with only this build's mod jar."""
    if os.path.exists(workdir):
        if fresh_world:
            shutil.rmtree(workdir)
    if not os.path.exists(workdir):
        shutil.copytree(BASE, workdir, symlinks=True)
        shutil.rmtree(os.path.join(workdir, "logs"), ignore_errors=True)
    mods = os.path.join(workdir, "mods")
    for f in os.listdir(mods):
        if f.startswith("tvc-"):
            os.remove(os.path.join(mods, f))
    shutil.copy(JARS[build], os.path.join(mods, "tvc-" + build + ".jar"))
    path = os.path.join(workdir, "server.properties")
    lines = open(path).read().splitlines()
    out, seen = [], set()
    for line in lines:
        key = line.split("=", 1)[0]
        if key in PROPERTIES:
            out.append(f"{key}={PROPERTIES[key]}")
            seen.add(key)
        else:
            out.append(line)
    for key, value in PROPERTIES.items():
        if key not in seen:
            out.append(f"{key}={value}")
    open(path, "w").write("\n".join(out) + "\n")


class Server:
    def __init__(self, workdir, heap="3G", extra_jvm=()):
        self.workdir = workdir
        self.heap = heap
        self.extra_jvm = list(extra_jvm)
        self.lines = queue.Queue()
        self.log = []

    def start(self, timeout=600):
        env = dict(os.environ)
        env.pop("_JAVA_OPTIONS", None)  # workspace default adds diagnostic flags; keep the JVM plain
        cmd = ["java", f"-Xms{self.heap}", f"-Xmx{self.heap}", *self.extra_jvm, "-jar", LAUNCHER, "nogui"]
        self.proc = subprocess.Popen(cmd, cwd=self.workdir, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                     stderr=subprocess.STDOUT, text=True, bufsize=1, env=env)
        threading.Thread(target=self._pump, daemon=True).start()
        return self.wait_for(r"Done \([\d.]+s\)! For help", timeout)

    def _pump(self):
        for line in self.proc.stdout:
            line = line.rstrip("\n")
            self.log.append(line)
            self.lines.put(line)
        self.lines.put(None)

    def cmd(self, command):
        self.proc.stdin.write(command + "\n")
        self.proc.stdin.flush()

    def wait_for(self, pattern, timeout=600):
        rx = re.compile(pattern)
        end = time.time() + timeout
        while time.time() < end:
            try:
                line = self.lines.get(timeout=max(0.1, end - time.time()))
            except queue.Empty:
                break
            if line is None:
                raise RuntimeError("server exited:\n" + "\n".join(self.log[-40:]))
            m = rx.search(line)
            if m:
                return m
        raise TimeoutError(f"timeout waiting for {pattern!r}:\n" + "\n".join(self.log[-20:]))

    def drain(self):
        while True:
            try:
                if self.lines.get_nowait() is None:
                    return
            except queue.Empty:
                return

    def stop(self, timeout=300):
        try:
            self.cmd("stop")
            self.proc.wait(timeout=timeout)
        except Exception:
            self.proc.kill()
