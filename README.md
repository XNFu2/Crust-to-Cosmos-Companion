# Crust to Cosmos Companion

English | [简体中文](README.zh-CN.md)

**Mostly developed by AI.** [XNFu](https://github.com/XNFu2) directs design, requirements, review, and feedback, and [gao918929](https://github.com/gao918929) provides ChatGPT 6.3 Astra usage quota support. Original code and assets are licensed under the [MIT License](LICENSE); third-party dependencies follow their respective licenses.

This is the companion mod for [Crust to Cosmos](https://github.com/XNFu2/Crust-to-Cosmos) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/crust-to-cosmos-companion)), targeting Minecraft 1.21.1 and NeoForge 21.1.268. It provides custom Immersive Engineering multiblocks, two standalone deep-space machines, processing recipes, geological prospecting, and modpack integration. Full progression depends on the modpack's recipes and quest book.

## Current Build

**0.6.9** adds an acquisition-hint tooltip to Flint Shards (without mentioning crafting recipes): in Survival, mining Gravel has a 25% chance to drop 2 extra Flint Shards.

**0.6.8** adds a dedicated JEI category, **Associated Veins**, for the 11 custom `crust_to_cosmos:ig_associated_vein` placements. Its client-side catalog reads the KubeJS data pack's `configured_feature`, `placed_feature`, and `neoforge/biome_modifier` JSON directly. Each page lists the dimension, height band (absolute Y or heightmap offset), rarity chance, vein shape/size/height/density, host blocks, and every ore with its per-host weight and percentage; host and ore slots support JEI lookups. This build also ships the final redrawn flint tool and shard textures from the 0.6.7 source.

**0.6.7** raises all five flint tools to 131 durability, the same as vanilla stone tools. A tool that reaches zero durability stays in the inventory instead of breaking, but cannot mine, attack, or perform tool actions until repaired; each flint shard now restores 48 durability. All five tool sprites (sword, pickaxe, axe, shovel, hoe) are redrawn on the exact vanilla Minecraft tool templates — the same pixel silhouettes, neck joins and handle layouts as the vanilla iron/stone/diamond tools — recoloured to the shared flint ramp `o/a/b/c/e` with one uniform near-black outline and the existing `t/w/h/r` flint-tool wood palette. The flint shard texture is an opaque 8×8-pixel knapped flint chunk (49 pixels) with a single uniform near-black outline `o`, a lit body `b` and a lower-right shadow `a`; all original highlights are removed and one four-pixel diagonal highlight `e` is added in the upper-left face.

**0.6.6** redraws the item textures for flint shards, sword, pickaxe, axe, shovel, and hoe. Run `python -B tools/flint_art.py` to verify all six textures and model references, or add `--write` to regenerate them.

**0.6.5** filters Brandon's Core `3.2.1.309` multiblock loading so that only objects in the `immersiveengineering`, `immersivepetroleum`, and `immersivetechnology` namespaces containing `pointsOfInterest` without `keys` are excluded from Brandon's Core's input copy. Original resources remain intact for Immersive Convergence. The optional dependency is strictly pinned to `[3.2.1.309]`. When upgrading Brandon's Core, check whether upstream has isolated the two formats: if resolved, remove the Mixin, loading condition, and version pin; otherwise re-verify method signatures and filtering scope before pinning the new version.

**0.6.4** adds flint shards, sword, axe, pickaxe, shovel, hoe, and component-preserving shard repair recipes. Mining gravel in survival has a 25% chance to drop 2 extra shards. All five tools have 96 durability and each shard restores 24 durability. Crafting recipes are supplied by the modpack. Items from removed third-party mods do not convert automatically—back up your save and handle legacy items before upgrading.

**0.6.3** optimizes structure validation, ticking, and projections for both deep-space machines. Placing or breaking a block only rebuilds affected neighboring models while still rendering the complete structure. The controller checks the redstone switch every tick and preserves hot-swapping across the four slots as well as legacy layout recognition. Developers can reproduce benchmarks via the [isolated performance test](tools/multiblocks/README.md#第三阶段性能对照).

**0.6.2** redesigns both Stage 3 machines. The Electromagnetic Separator connects two magnetic pole assemblies with crossbeams; the Plasma Refining Tower encloses a single discharge chamber with tall observation windows, vertical supports, and rear heat shielding. Only the new controller renders the chamber beam while processing (simplified starting at 24 blocks, disabled beyond 36 blocks or on Minimal particles). When Fusion is installed, the controller, redstone switch, gauges, fixed ports, four swap slots, and installed ports/upgrades share the casing's continuous outer frame only when formed; unformed or dismantled blocks retain individual borders, with functional icons painted directly onto connected textures. Total materials and slot positions are unchanged. Complete 0.6.0 and 0.6.1 structures can still form and disassemble; incomplete or mixed builds should be adjusted to the new layout.

**0.6.1** uses the [Fusion](https://github.com/SuperMartijn642/Fusion/tree/neoforge-1.21) `1.3.20` connected textures API on the client to connect casings, structural frames, containment glass, copper coils, and insulating rings (including in projections). Without Fusion, blocks render normally. Dedicated servers do not require Fusion. Copper columns and ceramic bands were adjusted while retaining recognition for complete legacy layouts—do not mix materials between old and new blueprints. See [generation and isolated verification](tools/multiblocks/README.md).

**0.6.0** converts the Electromagnetic Separator and Plasma Refining Tower to block-by-block formation. Dimensions, base material lists, and fixed ports remain unchanged. The controller retains the formed body ID while other positions keep their actual blocks. The five Immersive Engineering multiblock templates are unchanged. Dependency requirements below carry over from 0.5.1.

**0.5.1** removes the disassembly lighting patch for Immersive Convergence b125. Install IC `2.0.0-b126-release` or newer, which handles missing sky light data under ScalableLux natively. Pair with Immersive Technology `3.0.0-b1528-alpha` and the updated quest book. Instances staying on IC b125 should continue using companion `0.5.0`.

**0.5.0** includes the `0.4.1` observation progress fix, adds `crust_to_cosmos:ig_associated_vein`, and introduces the Mixin disabling vanilla giant iron and copper veins. Installing this version disables that generation path and requires Immersive Geology `0.9.1-b5526` plus matching supplemental ore vein data. Back up your world and validate on a copy; existing chunks will not regenerate ores. The observation change only affects CTC's client display and resend behavior without completing quests.

The [Crust to Cosmos main repository](https://github.com/XNFu2/Crust-to-Cosmos) includes the matching 16 vein JSON definitions and excavator scripts. Pair that data with companion `0.5.x` or this release—do not mix with `0.4.x`. Supplemental and native IG ores have been observed in new Overworld chunks; other dimensions and long-term balance remain pending playtesting.

## Deep-Space Construction

The Electromagnetic Separator occupies an 11×11×7 footprint; the Plasma Refining Tower occupies 9×9×15.

1. Hold the controller and sneak-right-click air to view layer-by-layer blueprints. The controller sits at the front center of layer 3—leave room for two layers beneath it when placing.
2. On a placed, unformed controller, Shift-right-click with an empty hand or the assembly tool to toggle the hologram projection. Missing blocks render translucently with the lowest incomplete layer highlighted. Holding a swappable part previews it in open slots; red highlights indicate obstructions, wrong blocks, or exceeding module limits.
3. Right-click the front of the controller with the assembly tool to place missing parts from your inventory (supports partial builds). Obstructions must be cleared manually.
4. Once complete, right-click the front with an empty hand to form the machine. Ensure all constituent blocks and adjacent chunks are loaded first.

Four shared gold slots (two front, two back on layer 2) can initially hold advanced industrial casings or pre-installed extra ports/modules. After formation, right-click a slot with a replacement part in your main hand to swap, or swap back to a casing to remove. Item input, item output, fluid input, and energy input ports can be added as needed and wired externally. Each upgrade module type is limited to 2 across the four slots: Parallel adds +16 per module (base 64, max 96), Speed reduces base processing time by 15% per module, and Energy reduces per-item energy by 10% per module. Active batches settle at their start-time cost, duration, and power. Item hatches hold 24 slots each, fluid tanks hold 96,000 mB, and the machine shares a 1,048,576 FE/t energy input cap.

Already-formed `0.5.1` machines load back using their original template, preserving ports and supporting swaps. Rebuild using the new template after dismantling or if not yet formed. When upgrading from `0.2.0`, drain fluids, remove items, and rebuild on a backup copy of your world. The five Immersive Engineering multiblocks continue to use the Engineer's Manual and standard formation.

## Development & Building

Requires **JDK 21** and **Gradle 9.2.1**. Prepare dependencies matching the [modpack mod list](https://github.com/XNFu2/Crust-to-Cosmos/blob/main/MODS.md), as specified in [build.gradle](build.gradle) (`compileOnly` and `localRuntime`), including Fusion `1.3.20`, Immersive Engineering, Immersive Geology, Immersive Petroleum, JEI, Jade, Xaero maps, and FTB Library / FTB Teams / FTB Quests `2101.1.42`. The build extracts matching nested dependencies from Xaero's World Map.

Place dependencies in `libs/` at the repository root, point `CTC_MODS_DIR` to an installed mods folder, or pass the path directly:

```sh
gradle build "-Pctc.instanceModsDir=/path/to/minecraft/mods"
```

The first build requires network access to download Gradle plugins and NeoForge dependencies. The repository omits the third-party Gradle Wrapper; generate one locally with `gradle wrapper --gradle-version 9.2.1 --distribution-type bin`. Output is written to `build/libs/crust_to_cosmos-0.6.9.jar` without touching any game instance. Close the game, back up the old file, and keep only one enabled companion JAR installed.

## Verification

Source checks require Python 3.11+ with `nbtlib`, NumPy, and Pillow:

```sh
python -B tools/check_advanced.py
python -B tools/test_check_advanced.py
python -B tools/multiblocks/generate.py --check --refining-only --materials
python -B tools/generate_machine_panels.py --check --advanced-only
python -B tools/check_advanced.py --jar build/libs/crust_to_cosmos-0.6.9.jar
```

These checks cover deep-space machine source constraints and shipped assets, not in-game visuals, frame rate, or third-party protection mods. Use `--rerun-tasks` for a forced recompile and preserve the IDE run configurations under `build/moddev/`.

## Contributors

- [XNFu](https://github.com/XNFu2) — Project design, requirements, review, and feedback.
- [gao918929](https://github.com/gao918929) — ChatGPT 6.3 Astra usage quota support.
