# TrikiVals Creatures: rules for Claude

Fabric mod for Minecraft 1.21.11 (Java 21). The mod is in `trikivals-creatures/`; working files that
don't ship with the mod are in `external_res/`. A second mod, TrikiVals Region Spawning, is the Gradle subproject
`trikivals-creatures/region-spawning/` (own version `region_spawning_version`, own changelogs in that folder). Changes per version: `CHANGELOG.md` / `CHANGELOG.es.md`.

## Git workflow (must follow)

`main` is the release branch: only finished, tested work reaches it, and only through a pull request.
GitHub enforces this for everyone (no exceptions), and the hook `.claude/hooks/git-guard.sh` blocks
committing on `main`, pushing to `main` and merging into `main` locally.

### Branches
- `feature/<name>`: new features and creatures. `fix/<name>`: fixes and small tweaks.
  `release/v<version>`: releases (see below). Names in lower case with dashes.
- Start from an up-to-date `main`: `git switch main`, `git pull`, then `git switch -c feature/<name>`
  (as separate commands). Never commit on `main`.
- Commit as you go and push the branch whenever useful. Never rebase or force-push a pushed branch.
- On long branches, bring `main` in every few days and before finishing:
  `git fetch origin` then `git merge origin/main` (see Conflicts).
- Changelog: when a change is done, add one line under `## [Unreleased]` in **both**
  `CHANGELOG.md` (English) and `CHANGELOG.es.md` (Spanish), in the right group
  (Added / Changed / Fixed / Development; in Spanish: Añadido / Cambiado / Arreglado / Desarrollo).
  Write for players and TrikiVals, not for programmers. Skip changes nobody will notice.

### Finishing a branch (only when the user says the work is done)
1. Ask whether it was tested in game (which test-plan steps). If not, stop: untested work doesn't go to `main`.
2. Changelog lines in both files; `test-plan.md` and the feature's note up to date.
3. `git fetch origin` and `git merge origin/main` (resolve conflicts as below). If models changed, run the
   Blockbench check (see below). Push the branch.
4. Open the pull request: `gh pr create --base main --head <branch> --title "<short title>" --body "<body>"`.
   Fill in the sections of `.github/pull_request_template.md`: what changes, how it was tested.
5. **Review mode:** if the user asked not to merge, or `TVC_PR_REVIEW` is `1` (`echo $TVC_PR_REVIEW`),
   stop here and give the user the pull request's link. Otherwise merge it yourself:
   - `gh pr checks <number> --watch` and wait for every check.
   - All passed: `gh pr merge <number> --merge --delete-branch` (always a merge commit, never squash or rebase).
   - A check failed: tell the user which one and why (`gh run view <run id> --log-failed`), fix it on the
     branch, push, and wait again. Never merge with a failing check and never use `--admin`.
   - GitHub says the branch is out of date: `git merge origin/main` again, push, wait again.
6. After the merge: `git switch main`, `git pull`, `git fetch --prune`, and delete the local branch if it
   is still there (`git branch -d <branch>`). Tell the user it's merged.

Review mode is set per person in `.claude/settings.local.json` (not shared):
`{ "env": { "TVC_PR_REVIEW": "1" } }`.

### Conflicts
The user may not know git: explain every conflict in plain words, without git jargon.
- **Generated files** (`getTexturedModelData()` in model classes, block JSON listed in
  `external_res/blockbench/models.json`): don't merge them by hand. Resolve the `.bbmodel` first, then ask
  and regenerate them with the Blockbench check's `--fix`.
- **Both sides added different things** (new keys in the lang files, new entries in a list, different
  parts of a file): keep both, check the file is still valid (JSON parses), and tell the user what you
  combined.
- **Both sides changed the same thing differently**, or a `.bbmodel`, texture or other binary file changed
  on both sides: stop and ask. For each conflict say where, what each side has, and where it came from,
  e.g. "In PejelagartoEntity the speed is 0.3 on your branch and 0.25 on main (TrikiVals's tweak,
  'Tune Pejelagarto speed'). Which one stays?". A `.bbmodel` can't be mixed: the user picks one version
  and the other change is redone in Blockbench.
- If unsure, `git merge --abort` and ask. Never pick a side silently.
- After resolving: commit the merge, run the build and the Blockbench check, push. If gameplay code was in
  conflict, ask the user to test that part in game again before merging.

### Releases (only when the user asks for one)
1. From an up-to-date `main`. Read `## [Unreleased]` in `CHANGELOG.md` and propose the version, with the
   reason. The biggest change decides: **X** for a milestone or a big new system, **Y** for new creatures
   or features, **Z** for only fixes and tweaks (`2.0.0` → `3.0.0` / `2.1.0` / `2.0.1`). The user decides.
2. `git switch -c release/v<X.Y.Z>-<minecraft_version>` (e.g. `release/v2.0.0-1.21.11`).
3. Set `mod_version=<X.Y.Z>-<minecraft_version>` in `trikivals-creatures/gradle.properties` and the
   version in `README.md`. In both changelogs, add the version's heading right under `## [Unreleased]`:
   `## [<X.Y.Z>-<minecraft_version>] - <YYYY-MM-DD>`, so the unreleased lines move under it and
   `## [Unreleased]` stays empty on top.
4. Open and merge the pull request like any other (title `Release v<version>`; review mode applies). The
   "Version check" makes sure the version goes up, the branch name matches and both changelogs have the section.
5. After the merge, `.github/workflows/release.yml` tags `v<version>` and publishes the GitHub release with
   the jar and the changelog section (English, then Spanish). Check it with `gh release view v<version>`.
   Tags are never moved or deleted.

**TrikiVals Region Spawning** is released the same way, separately: branch `release/region-spawning-v<version>`,
`region_spawning_version` in `trikivals-creatures/gradle.properties`, the changelogs in `region-spawning/`, tag
`region-spawning-v<version>`. Before releasing it, set `region_spawning_min_creatures` to the oldest released
TrikiVals Creatures that works with it. `0.0.0` means never released (first release: `1.0.0`).

**Patch release from a fix branch** (when the user wants a fix published on its own): on the `fix/...`
branch, set the next patch version (`X.Y.Z` -> `X.Y.(Z+1)` after the newest release tag, same Minecraft
version) as in step 3, and move the fix's changelog lines under the new heading. Allowed only when nothing
else is waiting under `## [Unreleased]`; otherwise use a `release/v...` branch. "Version check" enforces
it, and the merge publishes the release as in step 5. Feature branches never change the version.

### Tools
The GitHub CLI (`gh`) must be installed and logged in (`gh auth status`). If not, tell the user:
`winget install GitHub.cli`, then `gh auth login`.

## Testing a new creature's spawning (must follow)

A new creature that spawns naturally is not done until its region spawning has been tested with a high weight:
give it its spawn rules (`spawnRules(...)`), then have the user run, in `external_res/test-runner`,
`.\run-tests.ps1 -Preset region -Creatures <creature>`. The run creates the test region (weight 1000) from code, so
there is no test data to add. If it needs other ground than grass or deeper water, give it its own scene in
`RegionScenes`.

## Blockbench models (must follow)

The `.bbmodel` files in `external_res/blockbench/` are the source of every model. These files are
**generated** from them and must never be edited by hand:
- the body of `getTexturedModelData()` in each entity model class (`...Model.java`);
- the block model JSON files listed in `external_res/blockbench/models.json` (e.g. the egg templates).

`external_res/blockbench/models.json` lists every `.bbmodel` and what it generates.
`external_res/blockbench/scripts/check_models.py` validates all of them.

### After changing any .bbmodel, and before every commit that touches models
1. Run `python external_res/blockbench/scripts/check_models.py`.
2. Show the user the **whole report**. Findings are:
   - **ERROR**: the game would break or show something different from Blockbench, or a rule that is
     always applied was skipped (rotated cubes not moved to groups, Java model or block JSON out of
     sync, UVs the game can't show, model not listed in models.json). Errors block the commit.
   - **WARNING**: works but could be better (face budget, texture size, model format). Warnings don't
     block the commit.
3. **Ask the user whether to fix them. Never fix without a clear yes** (yes / y / sí / vale...).
   - Errors marked `[fixable]`: on yes, run `python external_res/blockbench/scripts/check_models.py --fix`.
     It moves cube rotations into groups (`group_rotations.py`), regenerates the Java model or block
     JSON, and creates a missing model class from a template. Then show the new report and list the
     changed files.
   - Errors not marked fixable must be fixed in Blockbench (say what to change).
   - Warnings: ask whether to fix them in Blockbench or keep the model as intended. If intended, run
     `python external_res/blockbench/scripts/check_models.py --accept MODEL.bbmodel --note "why"`. The
     warning then stops until the value grows past what was accepted.
4. After a fix, tell the user to **test the model in game** before pushing.

The commit hook in `.claude/settings.json` runs the same check before every `git commit` with model
changes: errors block the commit, warnings ask for confirmation. Never work around it (no editing the
hooks or models.json to silence it, no committing in another way). CI runs the check again on every
push and shows the report on the run's summary page.

### Adding a new model
- Entity: save as **Generic Model** (`Name.bbmodel`, e.g. `DracoPez.bbmodel`). Its class is
  `trikivals-creatures/src/main/java/com/jordi/trikivalscreatures/entity/<name lowercase>/render/<Name>Model.java`.
  Add the entry to `models.json` with `"type": "entity"`, the `"java"` path and the `"budget"`:
  `group` (fish, herds, small animals: 300 faces) or `single` (mounts, rare or big creatures: 1,000 faces).
  `--fix` creates the class if it doesn't exist; registering the model layer in
  `TrikiValsCreaturesClient` and writing the renderer are done by hand.
- Block: save as **Java Block/Item**, add an entry with `"type": "block"` and its `"outputs"` (the JSON
  files, and which cubes go in each one).
- Rotate groups, not single cubes. Every cube must be inside a group. Textures at most 128x128.

### Python
The SessionStart hook (`.claude/hooks/ensure-python.sh`) makes sure `python` and `python3` work, and
installs Python 3.12 for the current user with winget if neither does. If it reports that Python is
missing, tell the user.
