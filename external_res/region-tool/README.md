# TrikiVals Region Tool

Desktop tool (MCA Selector style) for the TrikiVals Creatures mod: open a world save, see its map, and
(from step 2 on) paint regions and subregions on chunks and set which creatures spawn in each one.
Design and decisions: project doc `claude/region-tool.md`.

**Status: step 1 of 6, read-only viewer.** It opens a world, renders the map of every dimension, and
shows the region data already in the chunks (written in game with `/tvcregion`). Nothing is written
to the world yet.

## Run it
Needs Java 21 (the one used for modding is fine).

```
cd external_res\region-tool
.\gradlew.bat run                                   # opens the last world used
.\gradlew.bat run -Pworld="C:\Users\...\saves\MyWorld"
```
or build the jar once and double-click it (or use `run-region-tool.bat`):
```
.\gradlew.bat jar          # -> build\libs\region-tool.jar
```
Close Minecraft (or at least leave the world) before opening a world you're playing: the tool only
reads in this step, but from step 3 on it refuses to save while the game has the world open.

## Using it (step 1)
- **Open world...**: pick the save folder (the one with `level.dat`, usually in `%APPDATA%\.minecraft\saves`).
- **Dimension**: every dimension in the save (Overworld, Nether, End, custom ones), with its chunk count.
- **Map**: mouse wheel zooms around the cursor; right or middle drag moves the map; `+` / `-` zoom too.
  - Left click selects a chunk; **Shift**+click adds; **Ctrl**+click adds/removes; left drag selects a rectangle; **Esc** clears.
  - Regions are a coloured fill, subregions a coloured hatching (a second subregion on the same chunk uses another angle).
  - Ungenerated chunks show as empty background.
- **Left bar**: regions and subregions found in the world (all dimensions), in groups (all "Ungrouped" until
  step 2). The arrow folds a group in the list; the eye shows or hides a region on the map (the group's eye
  hides/shows all of them). Create and Edit come in step 2.
- **Right bar**: the selected chunk's data (one chunk: position, blocks, region file, status, times,
  surface block and biome, region and subregions; several chunks: position + region + subregions each).
- The two side-bar buttons at the ends of the top bar hide or show the bars.
- **Language**: Spanish (Espanol) / English, saved for next time.

The tool keeps its own settings in `%APPDATA%\TrikiVals Region Tool\` (never in the world or Minecraft).

## Checks (for development)
- `.\gradlew.bat checkFormats`: reads `test-world\` and checks the region data, NBT read/write, LZ4,
  rendering and JSON (prints PASS/FAIL).
- `.\gradlew.bat uiCheck`: opens `test-world\` in the tool, clicks around and saves screenshots to
  `build\ui-check\` (don't touch the mouse while it runs).

### The test world
`test-world\` (not in git, ~21 MB) was made with the real mod (1.1.1) on the benchmark server:
seed `tvcregiontool`, a 24 x 24 chunk area force-loaded in the Overworld and 12 x 12 in the Nether, then
tagged from the server console with the commands in `test-world-commands.txt` (109 commands: region only,
region + subregions, a subregion without a region, a patch across a region-file border, the Nether).
To make it again: run those commands with `/execute positioned ... run tvcregion ...` on any server
with the mod, after `/forceload add` of the same area.

## Code map
- `nbt/`: NBT model, reader (can skip unneeded root tags) and writer.
- `mca/`: region files (`.mca`, all compression types incl. LZ4 and external `.mcc` chunks).
- `world/`: save + dimensions, the scan of every chunk's region data (`DimensionIndex`), `ChunkTags`
  (the mod's attachment format), extra details for one chunk.
- `render/`: block colours, biome tints, the terrain renderer (one 512 x 512 image per region file), tile cache.
- `data/`: JSON, settings, names from the world's datapack, the region catalog.
- `ui/`: theme, texts (`resources/lang/es.properties`, `en.properties`), main window, map, lists, chunk bar.
