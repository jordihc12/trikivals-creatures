# Benchmark scripts (TrikiVals Creatures)

Used on 2026-12-03 to benchmark the pre-trait vs post-trait builds (results in the claude.ai project:
`claude/benchmark-results.md`). They run a headless Fabric dedicated server from `benchmark-server.zip`
(unzipped to /home/claude/bench/base in Claude's workspace) and drive it through its console.

- `harness.py` — copies the server, swaps in one mod jar, sets server.properties (flat world, seed 20261203,
  offline, never pauses, watchdog off), starts it and sends console commands. Jar paths are in `JARS`.
- `bench.py` — round 1: scene (Palgaster pen, Pejelagarto pen with pond, DracoPez aquarium) and scenarios
  empty / palgaster300 / pejelagarto300 / dracopez300 / mixed. `python3 bench.py <reps> <scenario>...`
- `bench2.py` — round 2: plains300 / jungle300 / jungle_prey (100 wild jungle + 30 tough cows) / mounts, with a
  freeze guard (a 300-tick chunk over 90 s = STALL). `python3 bench2.py <reps> <scenario>:<build,build>...`
- `profile.py` — one Java Flight Recorder run per build and a breakdown of where the server thread spends time.
- `stall.py` — repeats a scenario until the server freezes, then saves thread dumps of the server thread.
- `vanilla.py` — the same scene with 300 vanilla mobs (cow, horse, axolotl, cod, tropical fish).
- `analyze_client.py` — analysis of the client benchmark (frame times; see `../client/README.md`).
  `python3 analyze_client.py ../results/client/<session>`

Measurement: `/tick sprint N` reports ms per tick. Builds are alternated between repetitions.
