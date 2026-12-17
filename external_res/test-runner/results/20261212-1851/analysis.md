# Analysis - test session 20261212-1851 (preset region)

Claude, 2026-12-12 19:30. Build: `trikivals-creatures-1.1.1-1.21.11.jar` (18:44, sha256 F1207BD0...), `tvc-tests.jar` (18:44, EBC9A8EF...), branch `feature/custom-spawn`. Run took 122 s, status ok, no crash, no retry.

## Result: 7 passed, 0 failed, 1 skipped

| Step | Check | Result |
|---|---|---|
| G10-17 | no Pejelagarto first seen outside the 16 tagged chunks | pass |
| G10-18 | Pejelagartos spawn in the tagged chunks | pass (5 in 24,000 ticks) |
| G10-19 | natural spawns take the entry's variants | pass (5/5 sand) |
| G10-21 | DracoPez spawn only in the tagged part of the pool | pass (74 tagged, 0 untagged) |
| G10-23 | plain DracoPez 80 blocks away despawns | pass |
| G10-24 | DracoPez from a bucket stays | pass |
| G10-25 | named DracoPez stays | pass |
| G10-1..16, 19, 20, 23..26 | the 18 GameTests | **skipped: no tests registered** |

So in the real production jar: region tagging through `/tvcregion`, the spawning mixin, region variants and the DracoPez DespawnTrait all work as designed.

## Log (latest.log)
- Data: `[Region data] Loaded 4 regions, 11 subregions, spawn entries for 2 creatures` = the mod's example data (2/5) + the test data (2/6). The only `[Region data]` warnings are the two deliberate broken test entries (entry 6: both region and subregion; entry 7: variant 'blue'). Good.
- No errors, no mixin failures. Unrelated warnings: Palgaster mesh over its render budget (known), one empty tropical-fish sound event (DracoPez ambient sound, vanilla's event is empty in 1.21.11; harmless).

## Issue 1 (test setup): the GameTests didn't run
The Fabric API jar installed in Prism doesn't bundle the GameTest module (`fabric-gametest-api-v1`): the mod list in latest.log has every Fabric API module except it. In a dev run Loom adds it, so this only shows in production. Without it nobody reads the test mod's `fabric-gametest` entrypoint.
**Fixed (19:30):** `build.gradle` now nests the production `fabric-gametest-api-v1` jar inside `tvc-tests.jar` (jar-in-jar), and the test mod now *requires* that module, so it can't be silently missing again. Vanilla's `/test` command is registered in production too (checked).

## Issue 2 (test setup): screenshots show only one block
Both screenshots are a single block texture filling the frame: the scene teleported the player 40 blocks up, but a creative player who isn't flying falls, so at screenshot time the camera was against the grass (land) / the pool floor (water). Also, at the default Entity Distance small mobs aren't drawn beyond ~23 blocks.
**Fixed (19:30):** spectator mode just for the screenshot, Entity Distance set to 500% (as the benchmark does).

## Next
Rerun: `.\run-tests.ps1 -Preset region` (it rebuilds both jars). Expected: 18 GameTests in the report + the same 7 scene checks, and two screenshots seen from above with glowing creatures.
