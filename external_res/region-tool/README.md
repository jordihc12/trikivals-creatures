# TrikiVals Region Tool

Desktop tool (MCA Selector style) for the TrikiVals Creatures mod: open a world save, see its map, and
(from step 2 on) paint regions and subregions on chunks and set which creatures spawn in each one.
Design and decisions: project doc `claude/region-tool.md`.

**Status: step 3 of 6, saving.** It opens a world, renders the map of every dimension, shows the region
data already in the chunks (written in game with `/tvcregion` or painted here), lets you create regions
and subregions (with their creatures), paint them, and save everything into the world (chunks + the
`tvc-regions` datapack), with backups. Regions, groups and creature rows are also kept in the tool's library.

## Run it
Needs Java 21 (the one used for modding is fine). The first build downloads JavaFX for Windows from Maven
Central (only used for the real Windows folder picker); the jar includes it, so it's a Windows-only jar.

```
cd external_res\region-tool
.\gradlew.bat run                                   # asks which world to open
.\gradlew.bat run -Pworld="C:\Users\...\saves\MyWorld"
```
or build the jar once and double-click it (or use `run-region-tool.bat`):
```
.\gradlew.bat jar          # -> build\libs\region-tool.jar
```
Leave the world in Minecraft (or stop the server) before saving: the tool refuses to save while the game has
the world open.

## Using it
- **At start** (and after **File > Close World**, `Ctrl+W`): the "Abre un mundo" pop-up, with the 5 recent
  worlds (click one), a **drop zone** (drop a world folder, its `level.dat` or any file inside it), **Examinar...**
  (the Windows folder picker) and the **language**. The tool is only used with a world open: **Salir** (or closing
  the pop-up) quits; cancelling the folder picker comes back to the pop-up.
- **Open World...** (`Ctrl+O`): pick the save folder (the one with `level.dat`, usually in
  `%APPDATA%\.minecraft\saves`) in the Windows folder picker. If JavaFX can't start, the tool uses its own picker.
- **Close World** asks Save / Don't Save / Cancel when something is unsaved. The last world isn't reopened
  automatically any more; `run -Pworld=...` (or the jar with a folder argument) still opens one directly.
- **Dimension**: every dimension in the save (Overworld, Nether, End, custom ones), with its chunk count.
- **Map**: the wheel zooms around the cursor; **middle drag** moves the map (in every tool); `+` / `-` zoom too.
  - Regions are a coloured fill, subregions a coloured hatching (another angle for a second subregion).
  - Partly generated chunks are greyed out: they can't be painted. Ungenerated chunks are empty background.
- **Tools** (icon buttons in the top bar; the active one is highlighted): arrow = Select, brush = Brush,
  dashed rectangle = Area; curved arrows = Undo / Redo. The top bar only shows what the tool uses (the current
  brush for Brush and Area, the size for Brush).
- **Select tool** (`V`): left click selects a chunk; **Shift**+click adds; **Ctrl**+click adds/removes; left drag
  selects a rectangle; **Esc** clears. The right bar shows the selected chunk(s).
- **Brush tool** (`B`): click a region or subregion **name** in a list to make it the brush (it's highlighted
  and shown in the top bar). **Left click / drag paints, right click / drag erases.** A region brush sets the
  chunk's region; a subregion brush adds the subregion. Erasing only removes the brush's own region/subregion.
  **Size** 1 to 8 chunks (`[` and `]`). Only fully generated chunks take paint.
- **Area tool** (`R`): same brush; left drag shows a rectangle and **paints all of it when you release**; right
  drag erases it (red outline). One rectangle = one undo step.
- **Undo / Redo**: buttons, Edit menu or `Ctrl+Z` / `Ctrl+Y` (also `Ctrl+Shift+Z`). One brush stroke = one step.
  Selection changes are steps too, so a selection lost by a misclick comes back with `Ctrl+Z` (each dimension
  keeps its own selection).
- The top bar counts what's unsaved (chunks, and region names / creature rows).
- **Saving** (`Guardar` in the top bar, File > Save, `Ctrl+S`):
  - Refused while Minecraft (or a server) has the world open: the tool takes the world's `session.lock`, and keeps it
    while writing so the game can't open the world halfway.
  - A summary first (chunks and region files per dimension, the region list, the creature files, data moved from
    other datapacks, warnings), then a backup, then the writing, then every saved chunk is read back and checked.
    Any error puts the backup back.
  - Chunks: only `fabric:attachments` -> `trikivals-creatures:regions` changes; the rest of the chunk is read from
    disk at save time and kept, untouched chunks keep their exact bytes, each chunk keeps its compression (LZ4 chunks
    are written back as zlib, which Minecraft reads too). New files are swapped in only when complete.
  - Datapack `datapacks/tvc-regions/` (the tool owns it): `pack.mcmeta`, `regions.json` with the regions and
    sub-regions used on chunks, and a spawn file for **every** creature, all with `"replace": true` (a creature
    without rows gets an empty file, so the mod's example entries never apply). Region data in other datapacks is
    moved here and removed from them (a .zip pack is rewritten without those files).
  - Closing, opening another world, Reload with unsaved changes: Save / Don't Save / Cancel.
- **Backups** (File > Backups): in the tool's data folder, `backups/<world>-<id>/<date-time>/`, the last 5 of
  each world. Restore (the world must be closed in Minecraft; the current state is backed up first, so a restore
  can be undone; the world is read again), Open Folder, Clear This World's, Clear All.
- **Menu bar** (the top-bar buttons stay too); every item shows its shortcut, and Help > Keyboard Shortcuts
  (`F1`) lists them all:
  - **File**: Open World (`Ctrl+O`), Open Recent (last 5 worlds, Clear List), Dimension (`Ctrl+1/2/3`),
    Settings (`Ctrl+,`), Quit (`Ctrl+Q`).
  - **Edit**: Undo, Redo, Select / Brush / Area Paint, Brush Size (`[` / `]`), Filter Regions (coming later).
  - **View**: Reload World (`F5`, reads the world again keeping the dimension and the view; with unsaved
    changes it asks first, and the undo history is emptied), Chunk Grid (`G`) and Region File Grid (`Shift+G`)
    on/off (on = drawn when zoomed in enough; remembered), Go To (`Ctrl+G`, block position "X, Z" or the F3
    "X Y Z"; the map centres there and marks the spot), Reset Zoom (`Ctrl+0`, 100%).
  - **Selection**: Select All (`Ctrl+A`), Clear Selection (`Esc`), Invert Selection (`Ctrl+I`); only fully
    generated chunks; each one is an undo step. The right bar lists the first 200 chunks of a big selection.
  - **Help**: Keyboard Shortcuts (`F1`), About (version, the mod version in the world, GitHub link).
  - Single-key shortcuts (`V`, `B`, `R`, `G`...) don't fire while typing in a text field.
- **Settings** (File > Settings, `Ctrl+,`): three tabs, with Cancel / Apply / OK (Cancel puts everything back).
  - **General**: language, chunk / region file grid, region opacity on the map (20-80 %, shows at once), text size
    (90-130 %).
  - **Shortcuts**: click a key and press the new one (Esc cancels, Backspace = no key). If another action already
    uses it, a pop-up offers **Swap** or **Cancel**. Esc / Enter / Tab / Space / arrows alone and Ctrl+C/V/X can't
    be shortcuts. Restore All, or the arrow on a changed row for just that one. The mouse is fixed.
  - **Theme**: Dark, Light, High Contrast or Custom. Changing any colour switches to Custom and shows in the whole
    app at once. Copy from a preset; **Export / Import** a theme as a small `.json` to keep or share more.
  - Saved in `settings.json` in the tool's data folder (only the shortcuts you changed are written).
- **Create Region / Create Sub-Region** (under each list) / **Edit** (on each entry) open the pop-up:
  - **Nombre** (required, unique) and its **id** under it: filled from the name (lower case, no accents,
    other characters become `-`) until you edit the id yourself; clear it to make it follow again.
  - **Grupo**: optional, only for sorting the list (pick an existing one or type a new one).
  - **Tipo**: Region or Subregion. Id and type are locked while the region is painted on any chunk.
  - **Criaturas**: `+ Anadir Criatura` ("+ Add Creature") adds a row: weight (0 = doesn't spawn there), group size min-max
    (empty = the creature's default, shown greyed), variants (none ticked = by biome).
    Needs the world's creature file: `<world>\trikivals-creatures\region-tool-creatures.json`, which the mod
    (from this version on) writes every time the world loads. Open the world once in Minecraft with the mod.
  - **Eliminar** (Edit only) asks first and also removes it from every chunk (undoable).
  - Red messages for an empty or repeated name or id and for bad weights or group sizes.
- **Left bar**: regions and subregions in groups ("Sin Grupo" when none). The arrow folds a group in the list;
  the eye shows or hides a region on the map (the group's eye hides/shows all of them). A small hollow dot
  after a name = not painted anywhere yet.
- **Right bar**: the selected chunk's data (one chunk: position, dimension, status, times, surface block and
  biome, region and subregions; several chunks: position + region + subregions each).
- The two side-bar buttons at the ends of the top bar hide or show the bars. **Language**: Spanish / English.

The tool keeps its own files in `%APPDATA%\TrikiVals Region Tool\` (never in the world or Minecraft):
`settings.json` (language, recent worlds, bars) and `library.json` (every region and subregion with its name,
group, colour, eye, creature rows, plus folded groups). When a world is opened, its regions (from its chunks,
its datapack and the creature file) are added to the library, and for those the world's names and creature
rows win.

## Checks (for development)
- `.\gradlew.bat checkFormats`: reads `test-world\` and checks the region data, NBT read/write, LZ4,
  rendering, JSON, and the editing model (ids from names, brush rules, undo/redo, create/edit/delete,
  library, creature file and datapack spawn files), and saving on a temporary copy of the world (lock, backup,
  untouched chunks byte-identical, datapack, moving other packs' data, rollback, 5 backups, restore). Prints
  PASS/FAIL. `test-world\` itself is never written.
- `.\gradlew.bat uiCheck`: opens a copy of `test-world\` (in `build\ui-check\world\`) in the tool and clicks
  through it (paint, erase, undo, the Create pop-up with a creature, Edit, menus, Save, Backups and Restore,
  Settings, Close World, the start pop-up with its language list and drop zone) printing CHECK lines and saving screenshots to `build\ui-check\`
  (don't touch the mouse or keyboard while it runs; it uses its own settings folder).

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
- `data/`: JSON, settings, the creature file, the world's datapack (names, spawn files), the region catalog +
  library, creature rows.
- `save/`: world lock, backups, region file writer, datapack writer, the save/restore steps (`WorldSaver`).
- `edit/`: the world model (changes in memory on top of the scan, counts), undo history, ids from names.
- `ui/`: theme, texts (`resources/lang/es.properties`, `en.properties`), main window, menu bar (`Menus`) and
  shortcuts (`Shortcuts`), start pop-up (`StartDialog`), folder picker (`FolderPicker`, JavaFX), Backups window (`BackupsDialog`), Settings pop-up (`SettingsDialog`), live theme colours (`Theme`), map (tools, brush), lists, chunk bar, the Create/Edit pop-up, Go To / Shortcuts / About
  (`Dialogs`), small themed controls.
