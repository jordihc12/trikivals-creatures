# Automated tests (TrikiVals Creatures)

An unattended test session, like the client benchmark: a PowerShell script builds the mod, launches the
**tvc-test** Prism instance, a test mod runs the chosen **presets** in the real game with the real jar, writes a
report and quits. Claude analyses the results folder. Design: `claude/automated-testing.md` in the project.

Pieces:
- `trikivals-creatures/src/gametest/` - the tests (GameTests, scenes, session driver, test-only data). Built into
  `region-spawning/build/libs/tvc-tests.jar` by `.\gradlew.bat testsJar` (run in the `trikivals-creatures\trikivals-creatures`
  folder; in PowerShell the `.\` is needed). Never part of the release jar.
- `external_res/test-runner/run-tests.ps1` - this runner.
- `external_res/test-runner/results/<session>/` - output (git-ignored).

The **tvc-bench** instance stays as it is, for performance runs only.

## Presets

| Preset | What | Testing guide |
|---|---|---|
| `region` | Region Spawning: 17 GameTests + one spawning scene per creature (+ DracoPez despawn) | Group 10 |
| `all` | every preset | - |

## One-time setup (~10 min)

1. **Close Prism**, then create the instance from tvc-bench (same Minecraft 1.21.11, Fabric 0.18.2, Java, memory and
   window settings; the bench mod is left out; the bench's template world is copied as `tvctest-template`):
   ```
   cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\external_res\test-runner
   powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -SetupInstance
   ```
2. Start Prism once: **tvc-test** should be in the list. Its mods folder has only Fabric API (the script adds the
   TrikiVals jar and `tvc-tests.jar` for each run). No JVM argument is needed: the test mod switches on Fabric's
   GameTest registration itself.
3. (Only if step 1 said there was no bench template world) Launch tvc-test by hand, Singleplayer -> Create New World:
   name **`tvctest-template`**, Creative, Allow Commands On, World Type **Superflat** (default preset), Generate
   Structures Off. Enter the world, Save and Quit, quit the game.

Manual alternative to step 1: Add Instance -> 1.21.11, name `tvc-test` -> Install Fabric 0.18.2 -> Mods: Fabric API
0.139.4+1.21.11 -> then step 3.

## Running

```
cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\external_res\test-runner
powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Preset region -DryRun   # checks + plan only
powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Preset region           # builds, then runs (~10 min)
powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Preset region -Creatures pejelagarto
```

**Spawning scenes.** For every creature with natural spawns (or only the ones in `-Creatures`), the run creates a
test subregion from code (`tvctest_spawn_<creature>`, weight 1000, one of its variants) and checks: it spawns in the
tagged chunks, never outside them, and with that variant. A new creature is included automatically, without test
data. Land or water comes from its spawn group; one that needs other ground than grass, or deeper water, needs its
own scene in `RegionScenes`.

Options: `-Preset region,all`, `-SkipBuild` (use the jars already built), `-NoScreenshots`,
`-TimeoutMinutes 30`, `-PrismExe <path>` / `-PrismData <path>` if Prism isn't found, `-Instance <name>`.

What it does: `.\gradlew.bat build testsJar` in `trikivals-creatures` -> the newest `trikivals-creatures-*.jar`,
`trikivals-region-spawning-*.jar` and `tvc-tests.jar` into the instance's mods -> fresh copy of the template world as `tvctest` -> writes
`tvctest/control.properties` -> `prismlauncher --launch tvc-test` -> waits for `done.properties` (retries once on a
crash or timeout) -> copies the game's `latest.log` into the results. The PC is kept awake while it runs. Don't
touch the game window; watching is fine. Ctrl+C stops the script (close the game by hand then).

## Output (`results/<session>/`)
- `report.csv` - one row per check: preset, kind (gametest / scene), check, **guide_step** (e.g. `G10-8`),
  result (pass / fail / skip), millis, message.
- `session-log.txt` - the same, readable, plus the steps (the script echoes RESULT / FAIL lines while it runs).
- `screenshots/` - one per scene (Claude reviews them when you ask).
- `latest.log` - the game's log (look for `[Region data]` warnings and errors).
- `done.properties` (status, passed, failed, skipped), `control.used.properties`, `system-info.txt` (jars + SHA-256, branch), `run-log.txt`.
- A `retry/` folder if the first launch crashed.

Then: tell Claude the session folder name; it writes `analysis.md` there.

## Other ways to run the same tests
- **In game, by hand** (any throwaway singleplayer world of the tvc-test instance, or `runClient`): `/tvctest list`,
  `/tvctest run region [creature...]`, `/tvctest status`, `/tvctest stop`. Results in `<instance>/minecraft/tvctest/results/manual-<time>/`.
  The scenes build around 0,0 (a pool, tagged chunks) and kill every mob: don't use a world you care about.
- **GameTests only, headless** (no window, no scenes), in PowerShell:
  ```
  cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\trikivals-creatures
  .\gradlew.bat runGameTest -Ppreset=region
  ```
  Report: `build/gametest/region.xml`.
- **Vanilla command**: `/test run trikivals-creatures-test:region_tests_*` (in a world with tvc-tests.jar loaded).

## Notes
- The tests use their own data (`tvctest_*` regions in tvc-tests.jar), so they keep working when the real regions
  replace the example ones. Two entries in the test data are broken on purpose: the log shows two `[Region data]`
  warnings about them in every test run (test G10-1 checks them).
- Natural spawning is random: the scene checks allow for it, but a "no spawns" result once in a while can be chance.
  Rerun once before treating it as a bug.
