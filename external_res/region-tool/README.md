# TrikiVals Region Tool

Desktop tool (MCA Selector style) for the TrikiVals Creatures mod: open a world save, see its map, and
(from step 2 on) paint regions and subregions on chunks and set which creatures spawn in each one.
Design and decisions: project doc `claude/region-tool.md`.

**Status: step 4 of 6 (filter with region and creature modes, map tooltip, "Aparece aqui", region names, automatic colours and patterns).** It opens a world, renders the map of every dimension, shows the region
data of the world (its region map, or old tags in the chunks), lets you create regions and subregions (with their
creatures), paint them, and save everything into one file, `datapacks/tvc-regions.zip`, with backups. Since
2026-12-18 (project doc `claude/region-map-file.md`) the chunks are never written: the zip holds the region map too,
so it can be uploaded to a server and applied with `/reload`. Regions, groups and creature rows are also kept in the tool's library.
Step 4 adds the filter (regions, sub-regions, groups, or one creature), the map tooltip, "Aparece aqui" in the
right bar, region names on the map, automatic colours and sub-region patterns.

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
Saving only writes `datapacks/tvc-regions.zip`, so the world can stay open in Minecraft, and it can be a
downloaded copy of a server's world (see "A world on a server").

## A world on a server
1. Download from the server: the world's `region` folders (`region`, `DIM-1\region`, `DIM1\region`; only needed
   again to see newly explored land, an old copy is fine for painting), `datapacks\tvc-regions.zip` (if it exists)
   and `trikivals-creatures\region-tool-creatures.json`, into a folder with the world's `level.dat`.
2. Open that copy in the tool, paint, set the creatures, Save.
3. Upload `datapacks\tvc-regions.zip` into the server world's `datapacks` folder (replace the old one).
4. Run `/reload` on the server (console, or in game as an op). `/tvcregion get` shows a chunk's regions and spawns.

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
  - Regions are a coloured fill, sub-regions a coloured hatching with their own pattern (diagonal, cross, dots or
    vertical lines; the same pattern in the lists' samples).
  - **Automatic colours**: regions that touch never share a colour; sub-regions that touch or share a chunk never
    share a colour, sub-regions in the same chunk never share a pattern, and a sub-region's colour stands out from the
    regions it sits on. When a stroke causes a clash, the entry just painted gets a new colour (everywhere it
    appears; Ctrl+Z puts the old one back). The new colour prefers contrast with the terrain under it. No greys,
    white or black (those are the filter's colours); old ones are replaced. Clashes already in a world are fixed when
    it opens.
  - **Region names** (View > Region Names, `L`): one label per separate patch of a region, at its deepest chunk,
    white with a dark halo. **Every name shows from the same zoom up** (Settings > General, "Nombres de regiones
    desde el zoom", 100 % by default), whatever its length; a small patch gets its name once it's at least half as
    wide as the name on screen; bigger patches go first and a name that would land on another is skipped. Hidden
    with the eye closed; grey while filtering for regions that aren't filtered.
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
  - Allowed while Minecraft has the world open: only `datapacks/tvc-regions.zip` is written, never a chunk.
    `/reload` in the game (or on the server) applies it.
  - A summary first (tagged chunks per dimension and how many changed, the region list, the creature files, data
    moved from other datapacks, warnings), then a backup, then the zip is written (through a temporary file) and
    read back. Any error puts the backup back. Afterwards a pop-up says where the zip is (Abrir Carpeta) and how to
    put it on a server.
  - `tvc-regions.zip` (the tool owns it; entries sorted with fixed times, so the same data gives the same file):
    `pack.mcmeta`, `regions.json` with the regions and sub-regions used on chunks, a spawn file for **every**
    creature, and the **region map**, `data/trikivals-creatures/region_map/<namespace>/<dimension>.json` per
    dimension with tagged chunks (`{"replace": true, "regions": {"id": [[z, fromX, toX], ...]}, "subregions": {...}}`,
    rows sorted, neighbouring chunks merged), all with `"replace": true` (a creature without rows gets an empty
    file, so the mod's example entries never apply). Region data in other datapacks (region lists, spawn files and
    region maps) is moved here and removed from them (a .zip pack is rewritten without those files). The
    `tvc-regions` folder of older tool versions is replaced by the zip.
  - Every chunk can be painted, also partly generated and never generated ones (decision 4 of the region map note).
    One Area rectangle is limited to 512 x 512 chunks.
  - Worlds tagged the old way (tags inside the chunks, e.g. the old `/tvcregion set`) and with no region map yet:
    those tags are imported as unsaved changes and go into the zip on the next save. The chunks keep their old
    attachment (the mod doesn't read it any more).
  - Closing, opening another world, Reload with unsaved changes: Save / Don't Save / Cancel.
- **Backups** (File > Backups): in the tool's data folder, `backups/<world>-<id>/<date-time>/`, the last 5 of
  each world. Restore (the current state is backed up first, so a restore can be undone; the world is read again;
  only backups of older versions that hold region files need the world closed in Minecraft), Open Folder, Clear
  This World's, Clear All.
- **Menu bar** (the top-bar buttons stay too); every item shows its shortcut, and Help > Keyboard Shortcuts
  (`F1`) lists them all:
  - **File**: Open World (`Ctrl+O`), Open Recent (last 5 worlds, Clear List), Dimension (`Ctrl+1/2/3`),
    Settings (`Ctrl+,`), Quit (`Ctrl+Q`).
  - **Edit**: Undo, Redo, Select / Brush / Area Paint, Brush Size (`[` / `]`), Filter > Choose Filter (`F`) /
    Clear Filter (`Shift+F`).
  - **View**: Reload World (`F5`, reads the world again keeping the dimension and the view; with unsaved
    changes it asks first, and the undo history is emptied), Chunk Grid (`G`) and Region File Grid (`Shift+G`)
    on/off (on = drawn when zoomed in enough; remembered), Go To (`Ctrl+G`, block position "X, Z" or the F3
    "X Y Z"; the map centres there and marks the spot), Reset Zoom (`Ctrl+0`, 100%), Map Tooltip (`T`, on/off,
    remembered).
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
  the eye shows or hides a region on the map (the group's eye hides/shows all of them). Usage tags before
  Editar: **"sin usar"** (painted on no chunk in any dimension; the name is in italics; it isn't saved to the world
  until painted) and, in a quieter grey, **"otra dim."** (painted in another dimension but not in the one shown; the
  tooltip says where, e.g. "Nether (12 chunks)"). They follow painting and the dimension.
- **Filter** (top bar, after the tool options; `F` opens it, `Shift+F` clears it). Two tabs at the top of its list:
  **Regiones** (region mode, below) and **Criaturas** (creature mode): pick one creature (Tierra / Agua, with how many
  regions have a row for it); the map shows where it spawns with one heat colour ramp for every creature (pale lilac
  = its lowest weight in the world, deep violet = its highest), "0" on blocked (weight 0) chunks, everything else in
  greys; a legend (bottom left) shows the weights and "Aparece en N chunks aqui"; the tooltip adds its weight, group,
  variants and the entry that counts. Clicking the creature again, or any region row, goes back to region mode (the
  region choices are kept). Region mode is a multi-filter. The list has a
  search field (name or id, accents ignored; a group's name shows its entries), "Sin filtro", then Regiones and
  Sub-Regiones with their groups ("Sin Grupo", "Islas (3)") and entries, each with a check mark. **Clicking a row (or
  Enter) adds it or takes it out, and the list stays open**; a group row adds the whole group (live: entries added to
  the group later join the filter) or, when all of it is in, takes it out. "Sin filtro" clears; Esc or a click
  elsewhere closes. Right click in the left lists: Anadir al Filtro / Quitar del Filtro, Filtrar Este Grupo / Quitar
  Grupo del Filtro on group headers, Quitar Filtro.
  - A chunk shows when it has **any** filtered entry. Filtered entries keep their colour, **even with the eye
    closed**; the rest of the map is dimmed and every other region / sub-region is drawn in greys (eyes ignored):
    regions as a grey fill (mid grey on dark themes, darker on light ones), sub-regions as hatching with their usual
    pattern, near-white on a region and in the region grey without one. The terrain is drawn bright again only under
    a filtered **region**: a chunk that's in the filter because of a sub-region keeps the dimmed terrain and its
    region's grey, with the sub-region's coloured hatching on top.
  - The filter text (button, and the status bar's "Filtro: ... - N chunks aqui"): one entry = its name; one group =
    its name ("Islas (Region)" when both lists have an "Islas" group); only groups = "X grupos"; anything else = the
    entries counted ("2 regiones, 1 sub-region"). The status bar's tooltip lists the filtered entries.
  - Filtered entries (and filtered groups) have a funnel in the lists. Painting still works everywhere; if the brush
    isn't in the filter, the status bar warns that what you paint won't show. Deleted entries drop out of the filter;
    Reload keeps it; another world starts without one.
- **Map tooltip**: rest the cursor on a chunk for 0.4 s: its position, region and sub-regions (with their samples),
  and "generado a medias" for partly generated chunks. Moving to another chunk hides it; never while dragging or
  painting. View > Map Tooltip (`T`) turns it off.
- **Right bar**: the selected chunk's data (one chunk: position, dimension, status, times, surface block and
  biome, region and subregions; several chunks: position + region + subregions each).
  - **Aparece Aqui** (one chunk): every creature with a matching entry, Land then Water: weight (or "no aparece
    (peso 0)"), group (the creature's default marked "por defecto"), variants (or "regla del bioma"), the entry
    that counts ("por sub-region Nido de Pejelagartos") and the ones that lose, greyed. Same rule as the mod and
    `/tvcregion get`: the highest sub-region entry wins (a tie goes to the smallest id, the spawn files' order),
    else the region's. Uses the lists as they are now (unsaved rows and painting included). Only the region data:
    the biome and the game's block rules (sand, water, light) aren't checked. Several chunks: a short "Aparece"
    line each ("Pejelagarto 50 - DracoPez 6").
- The two side-bar buttons at the ends of the top bar hide or show the bars. **Language**: Spanish / English.

The tool keeps its own files in `%APPDATA%\TrikiVals Region Tool\` (never in the world or Minecraft):
`settings.json` (language, recent worlds, bars) and `library.json` (every region and subregion with its name,
group, colour, eye, creature rows, plus folded groups). When a world is opened, its regions (from its chunks,
its datapack and the creature file) are added to the library, and for those the world's names and creature
rows win.

## Packages for TrikiVals (Windows)
The tool's version follows the mod it goes with: **Region Tool 1.2.0 needs TrikiVals Creatures 1.2.0** or newer (region
spawning, the creature file the mod writes into the world). Older mod versions write no creature file.
Both include their own small Java (only the modules the tool uses), so nothing else needs installing. Run on
Windows, with the JDK 21 that runs Gradle (`jpackage` comes with it):
- `.\gradlew.bat packageZip` -> `build\dist\TrikiVals-Region-Tool-1.2.0.zip`: the portable folder ("unzip and
  double-click `TrikiVals Region Tool.exe`"), with `LEEME.txt` (the short Spanish guide) next to the .exe.
  About 35 MB.
- `.\gradlew.bat packageInstaller` -> `build\dist\installer\TrikiVals Region Tool-1.2.0.msi`: installer with a
  Start menu entry (group "TrikiVals"), a desktop shortcut, a choice of folder and an uninstaller. Needs the
  **WiX Toolset 3.x** on the PATH (https://github.com/wixtoolset/wix3/releases; open a new terminal after
  installing). A newer version's installer replaces the old one (fixed upgrade id). `LEEME.txt` is in the
  install folder's `app\` subfolder.
- `.\gradlew.bat packageAll`: both. The version comes from `build.gradle` (`version`), also shown in Help > About.
- Icon: the default Java icon for now (to be decided with TrikiVals).

## Checks (for development)
- `.\gradlew.bat checkFormats`: reads `test-world\` and checks the region data, NBT read/write, LZ4,
  rendering, JSON, and the editing model (ids from names, brush rules, undo/redo, create/edit/delete,
  library, creature file and datapack spawn files), saving (`SaveChecks`, on small worlds it builds itself, no
  test world needed: old chunk tags imported, saving with the world open, region files untouched, the zip and its
  region map, rows merged, the same data gives the same zip, moving other packs' data and maps, rollback, 5
  backups, restore; run alone with `java ... SaveChecks`), and
  "Aparece aqui" (`SpawnChecks`: the mod's example data, the testing guide's G10-7/8/9 cases, ties). Prints
  PASS/FAIL. `test-world\` itself is never written.
- `.\gradlew.bat uiCheck`: opens a copy of `test-world\` (in `build\ui-check\world\`) in the tool and clicks
  through it (paint, erase, undo, the Create pop-up with a creature, Edit, menus, Save, Backups and Restore,
  Settings, Close World, the start pop-up with its language list and drop zone, the filter, the map tooltip and
  "Aparece aqui") printing CHECK lines and saving screenshots to `build\ui-check\`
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
- `data/`: JSON, settings, the creature file, the world's datapack (names, spawn files, the region map
  `DatapackMap`), the region catalog +
  library, creature rows, `SpawnResolver` (which creatures spawn in a chunk, the mod's rule).
- `save/`: backups, the datapack writer (`tvc-regions.zip`), the save/restore steps (`WorldSaver`), the world lock
  (only for restoring old backups). `RegionWriter` (writing chunks) is no longer used since 2026-12-18.
- `edit/`: the world model (changes in memory on top of the region map, counts), undo history, ids from names.
- `ui/`: theme, texts (`resources/lang/es.properties`, `en.properties`), main window, menu bar (`Menus`) and
  shortcuts (`Shortcuts`), start pop-up (`StartDialog`), folder picker (`FolderPicker`, JavaFX), Backups window (`BackupsDialog`), Settings pop-up (`SettingsDialog`), the filter control (`FilterPicker`), live theme colours (`Theme`), map (tools, brush), lists, chunk bar, the Create/Edit pop-up, Go To / Shortcuts / About
  (`Dialogs`), small themed controls.
