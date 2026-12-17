# Analysis - run 20261212-2045 (preset region)

**Result: 25 passed, 0 failed, 0 skipped** in 123 s. Branch feature/custom-spawn, mod jar sha256 F1207BD0..., tests jar 960783...

First fully working run: the 18 GameTests registered through vanilla's test registry (log: "registered 18 test functions") and ran in one batch; the game didn't crash.

## GameTests (18/18 pass)
G10-1, 4, 6, 7, 8, 9, 10, 11, 12, 14, 15, 16, 19, 20, 23, 24, 25, 26. All under 1 s (G10-14 other dimensions the slowest at 966 ms, it loads chunks in the Nether and End).

## Scenes (7/7 pass)
- G10-17/18/19 land: 7 Pejelagartos in the 16 tagged chunks in 24000 ticks, none outside; all SAND (the entry's variant).
- G10-21 water: 75 DracoPez in the tagged part of the pool, 0 in the untagged part.
- G10-23/24/25: plain DracoPez despawned far away; the bucket and named ones stayed.

## Log
- The two `[Region data]` warnings (entry 6 needs region or subregion, entry 7 unknown variant 'blue') come from the test data pack's two entries broken on purpose; G10-1 checks them. Expected.
- Palgaster render budget warning: known, unrelated (claude/rendering-rules.md).
- No errors or exceptions.

## Screenshots
- g10_21_water_spawning.png: good. The pool from above, DracoPez clearly on one side only.
- g10_18_land_spawning.png: works, but the Pejelagartos are tiny dots at this height; hard to count from the picture. Possible later tweak: lower the camera for the land scene (not urgent, the check itself counts them).

## Next
Automated part of Group 10 done. Remaining: the [manual] steps in claude/testing-guide-group10.md.
