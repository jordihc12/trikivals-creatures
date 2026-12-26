# Client benchmark (TrikiVals Creatures)

Measures what the server benchmark can't: **frame rate (rendering) and riding**, pre-trait vs post-trait build,
plus vanilla mobs for reference. Same scene as the server benchmark (flat world, Palgaster pen, Pejelagarto pen
with pond, DracoPez aquarium).

Pieces (all in `external_res/benchmark-server/`; `results/` is git-ignored):
- `bench-mod/` - the **tvc-bench** mod (separate Fabric client mod; vanilla + Fabric API only, creatures by id).
  Both TrikiVals jars are measured exactly as built.
- `client/run-client-bench.ps1` - runs everything unattended through Prism Launcher.
- `scripts/analyze_client.py` - analysis (Claude runs it).
- `results/client/<session>/` - output.

## One-time setup (~20 min)

1. **Build the bench mod**: open a terminal in `benchmark-server\bench-mod` and run `gradlew.bat build`
   (same Gradle, Loom and Minecraft versions as the TrikiVals project, so nothing new to download).
   Result: `bench-mod\build\libs\tvc-bench-1.0.0.jar`.
2. **Prism instance** (Jordi uses the portable Prism in `Desktop\MINECRAFT\Tools\PrismLauncher-Windows-MinGW-w64-Portable-12.0.0`; its instances live in its own `instances` folder): Add Instance -> Minecraft **1.21.11**, name **`tvc-bench`** -> Edit -> Version ->
   Install Fabric -> loader **0.18.2**. (If Prism names the folder differently, check with right click ->
   Folder, and pass `-Instance <folder name>` to the script.)
3. **Mods** (Edit -> Mods): Download mods -> **Fabric API 0.139.4+1.21.11**; Add file -> `tvc-bench-1.0.0.jar`.
   Do **not** add a TrikiVals jar: the script puts the right one in for each run.
4. **Instance settings** (Edit -> Settings):
   - Java: memory **min 4096 MB, max 4096 MB** (equal, so the heap never resizes during a run); Java 21.
   - Game window: tick the override, **untick "Start Minecraft maximized"**, size **1920 x 1080**
     (the mod also sets the window size; maximized windows ignore it).
5. **Template world**: launch the instance by hand (only Fabric API + tvc-bench in mods). Click through any
   first-launch screens. Singleplayer -> Create New World:
   - World Name **`tvcbench-template`**, Game Mode Creative, Difficulty Easy, Allow Commands On
   - World tab: World Type **Superflat** (default preset), Seed **20261203**, Generate Structures **Off**
   - Create, wait until you are in the world, Esc -> Save and Quit to Title, quit the game.
6. **Use the RTX 4070**: Windows Settings -> System -> Display -> Graphics -> add the `javaw.exe` this instance
   uses (path shown in the instance's Java settings) -> Options -> **High performance**. The script stops after
   the first run if the game ran on the Intel GPU. (Optional: MSI Center "Discrete graphics mode" makes this
   certain, needs a reboot.)

## Before each session
- Laptop **plugged in**, Windows power mode **Best performance**, same MSI Center profile every session.
- Close browsers, Discord, Spotify, OBS... (the script warns about common ones).
- Main screen: the window opens on the primary display; the secondary screen can stay connected or not
  (the CSV headers record the monitor).
- Don't touch the game window while it runs (the camera is locked anyway). Watching is fine; Ctrl+C in the
  PowerShell window stops the script (then close the game by hand).

## Running

```
cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\external_res\benchmark-server\client
powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Quick -DryRun     # check setup + plan
powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Custom -Builds post -Scenarios empty,ride_palgaster   # 5-min smoke test
powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Quick              # ~25 min
powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Full               # ~2 h 25 min
```

| Mode | Reps | Scenarios | Extra | Time |
|---|---|---|---|---|
| Quick | 1 | empty, pejelagarto300, jungle_prey, albino_prey, axolotl_prey, dracopez300, mixed | - | ~30 min |
| Full | 3 | Quick + jungle300, axolotl300, cod300 | 1 JFR launch (jungle_prey, albino_prey, dracopez300) + 1 half-size launch (dracopez300, mixed) per build | ~2 h 30 min |

Scenarios (all in the Pejelagarto pen + pond, the DracoPez aquarium, or both; same camera for each pair):

| scenario | what | compare with |
|---|---|---|
| empty | scene only, camera straight down | baseline |
| pejelagarto300 | 300 Pejelagartos (plains, never attack) idle on land | axolotl300 |
| jungle300 | 300 wild jungle Pejelagartos, nothing to attack (they skip each other) | pejelagarto300 |
| jungle_prey | 100 wild jungle Pejelagartos + 30 cows with 2000 health (bitten all the time, never die) | axolotl_prey |
| albino_prey | 100 albino Pejelagartos (bite + spit) + 30 tough cows | jungle_prey, axolotl_prey |
| axolotl300 | 300 axolotls idle on the same land grid | pejelagarto300 |
| axolotl_prey | 100 axolotls hunting 30 tough cod in the pen's pond | jungle_prey |
| dracopez300 / cod300 | 300 in the aquarium | each other |
| mixed | 150 Pejelagartos + 150 DracoPez, camera straight down | - |

Hunting scenes log every second how many prey are hurt and how many spit projectiles are flying, so the analysis
can confirm the hunt really happened. Palgaster scenarios (palgaster300, horse300, ride_palgaster, ride_horse)
still exist for `-Scenarios` / `/tvcbench run`, but are no longer in Quick/Full.
| Custom | `-Reps` | `-Scenarios a,b,c` | `-Jfr`, `-HalfSizeCheck`, `-Builds post` | - |

**Resource pack runs** (e.g. the Palgaster textures at 128x128): put the zip in `client\resourcepacks\`
(`tvc-palgaster-128.zip` is there) and add `-ResourcePack tvc-palgaster-128.zip`. With `-PackCompare`, each
build and repetition is run twice in the same session, without and with the pack (order alternates), so the
comparison isn't skewed by a different day or temperature. Pack launches go to folders ending in `-pack`.
The script copies the zip into the instance's `resourcepacks` folder; the mod enables exactly the packs listed
for that launch and reloads resources (like F3+T), and every other launch explicitly runs with no pack, so a
pack never stays on by accident. options.txt is not changed.

```
.\run-client-bench.ps1 -Mode Custom -Builds post -Scenarios palgaster300,mixed,ride_palgaster -Reps 3 -ResourcePack tvc-palgaster-128.zip -PackCompare
```

Other options: `-Fullscreen` (2560x1440 on the main screen instead of a 1920x1080 window), `-WarmupSeconds`,
`-MeasureSeconds`, `-CooldownSeconds` (default 60, between launches, for laptop temperatures),
`-PrismExe <path to prismlauncher.exe>` if the script doesn't find Prism (it looks in `Desktop\MINECRAFT\Tools\PrismLauncher*`
(portable) and the normal install folders; a portable Prism's instances are taken from the exe's folder, or give `-PrismData`).

Each launch: one TrikiVals jar into `mods` (as `trikivals-creatures.jar`), fresh copy of the template world,
`tvcbench/control.properties` written, Prism `--launch tvc-bench`; the mod opens the world, runs the
scenarios, writes `done.properties` and quits. A crash or timeout is retried once (Minecraft's
`latest.log` is kept). Builds alternate pre/post, post/pre; scenario order rotates per repetition.

## What a scenario does
Clear all entities, rebuild the scene, spectator at a fixed camera (locked), summon the creatures on the
same grids as the server benchmark, wait until the client sees them and the terrain is built, 20 s warm-up,
**60 s recording of every frame**. Riding: creative, saddled mount on open ground, simulated forward key,
steering along a circle (radius ~21), first person, 10 s warm-up + 60 s.

Fixed in code at the start of every session (and recorded in each CSV header): graphics preset Fancy, render
distance 8, simulation distance 6, VSync off, max FPS unlimited, "reduce FPS when" = minimized only (the
default AFK limit would cap unattended runs at 30 FPS), particles minimal, FOV 70, HUD hidden, pause on lost
focus off, **Entity Distance 500%** (at the default 100% Minecraft doesn't draw small mobs far away:
a Pejelagarto disappears beyond ~23 blocks, a cod beyond ~28, so they wouldn't be measured). Before each
measurement the mod logs how many entities are actually drawn per frame and warns below 90% of the expected.

## Output (per launch folder `<build>-r<rep>/`)
- `<build>-r<rep>-<scenario>-frames.csv`: every frame (frame time, client tick time in that frame)
- `...-seconds.csv`: per second (FPS, entities seen/rendered, integrated-server tick ms, heap, mount speed)
- `summary.csv`, `bench-log.txt`, `done.properties`, `control.used.properties`, `.jfr` on JFR launches
- session folder: `run-log.txt`, `system-info.txt` (CPU, GPU + driver, RAM, screens, power plan, jar hashes),
  `summary-all.csv`

Header lines (`# key=value`) in every CSV: build, jar + SHA-256, Minecraft/Fabric/mod versions, Java + JVM
args, GPU renderer/driver (from the game), framebuffer and monitor, all video options.

## Manual use (in any singleplayer world of the instance, with a TrikiVals jar in mods)
`/tvcbench list`, `/tvcbench scene palgaster300` (build the scene, no measurement), `/tvcbench run mixed`,
`/tvcbench all quick|full`, `/tvcbench pack tvc-palgaster-128.zip` / `/tvcbench pack none` (load / unload a
pack from the instance's `resourcepacks`), `/tvcbench status`, `/tvcbench stop`. Results go to
`<instance>/minecraft/tvcbench/results/manual-<time>/`. The HUD is hidden while it runs (F1 brings it back).
Careful: it clears all entities in the world and builds the scene around 0,0.
