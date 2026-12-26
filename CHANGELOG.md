# Changelog

All notable changes to TrikiVals Creatures. Spanish version: [CHANGELOG.es.md](CHANGELOG.es.md).

Versions are `X.Y.Z-<Minecraft version>` and each one is a GitHub release (tag `vX.Y.Z-<Minecraft version>`):
- **X**: a milestone or a big new system.
- **Y**: new creatures or features.
- **Z**: only fixes and small tweaks.

New work goes under *Unreleased* when it's merged into `main`; a release moves it under its version.

## [Unreleased]

### Changed
- DracoPez: despawns like vanilla fish, except once let out of a bucket or named.

### Development
- Region spawning is its own mod, TrikiVals Region Spawning, with its own versions and changelog
  (`trikivals-creatures/region-spawning/`).

## [2.0.1-1.21.11] - 2026-12-18

### Fixed
- DracoPez: drawn correctly with Sodium (and Iris). Before, its whole texture was repeated over every face.

### Development
- Fix branches can publish a patch release (the next Z version) when nothing else is waiting under Unreleased.
- Test instances in `trikivals-creatures/test-instances/`: *Sodium Client* (`runClient`, with Sodium) and *Vanilla Client* (`runClient2`, Player2), plus the dev server; Mod Menu in both.
- Fabric API 0.141.6 for development (Sodium needs 0.140 or newer).

## [2.0.0-1.21.11] - 2026-12-17

### Added
- Trait system: every creature is built from reusable traits (behaviour pieces), so new creatures share tested code.
- Breeding: DracoPez breed with glow berries; babies mix their parents' size and fin colour. Tamed Pejelagartos breed with rabbit.
- Pejelagarto eggs: a Pejelagarto lays an egg on sand after breeding; eggs stack up to 4, crack and hatch a baby of the parent's variant.
- Traits ready for future creatures (only on test creatures for now): wall climbing, ridden flying, mounts with saddles and seats, taming by riding, and mount storage with pages and upgrades.

### Changed
- DracoPez: much lighter to draw (from about 1,200 to under 300 faces per fish), so large schools no longer drop the frame rate.

### Development
- Blockbench model check (`external_res/blockbench/scripts/check_models.py`): Java models and block JSON are generated from the `.bbmodel` files and checked on every commit and push.
- Development workflow: `main` only changes through pull requests, releases are tagged and published automatically.

## [1.1.1-1.21.11]

- Release notes were not recorded for this version.

## [1.1.0-1.21.11]

- Release notes were not recorded for this version.

## [1.0.0-1.21.11]

- First version: Pejelagarto, DracoPez and Palgaster.
