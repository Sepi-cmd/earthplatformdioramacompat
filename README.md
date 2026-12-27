# Earth Platform Diorama Compat

A small NeoForge 1.21.1 compatibility mod between [Earth Platform](https://github.com/pirut/earth-platform) and [Diorama](https://github.com/SunkenInTime/minecraft-orthogonal-map).

Earth Platform stores terrain in cubic sections with real Earth elevation, while the vanilla `earthplatform:cubic` dimension only has a 16-block-tall carrier chunk. Diorama read those empty carrier chunks, so its map was blank and could freeze while trying to snapshot them.

## What it does

- Builds Diorama chunk snapshots from Earth Platform's loaded client cubes: blocks, biomes, and sky/block light.
- Sets Diorama's vertical map bounds to the Earth cubes loaded around the player instead of the 16-block vanilla dimension height.
- Stops Diorama from importing or snapshotting the empty vanilla carrier chunks in `earthplatform:cubic`.
- Refreshes columns when Earth Platform reports column changes (new cubes, column tops, block edits).
- Clears a stale "first GPU bake" marker left behind when a previous game process was killed, so Diorama can check and use GPU baking again. Genuine saved GPU failures are left alone.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.178 or newer
- Earth Platform `0.1.0-beta.99` (the combined-99 NeoForge build)
- Diorama `0.16.0+neoforge-1.21.1`

Place this mod's jar in the `mods` folder next to the NeoForge builds of Earth Platform and Diorama.

## Notes

- Terrain on the map comes from Earth cubes currently loaded around the player, so the live map covers that loaded radius. It grows as Earth streams in nearby cubes.
- Map bounds are fixed to a vertical band around the player's cube at world load, matching Earth's loaded vertical cube radius.
- GPU tile baking is Diorama's own backend. Keep `gpuBaking` enabled in Diorama's settings (it is on by default) and do not set `DIORAMA_GPU_BAKE=0`. Diorama still checks your GPU the first time and keeps its normal safe fallback if the GPU is genuinely unsupported or mismatched.

## Building

The two compile-only dependency jars are not redistributed in this repository. Download them into `libs/` with these names:

- `libs/diorama-0.16.0+neoforge-1.21.1.jar`
- `libs/earthplatform-combined-99-neoforge.jar` (from the Earth Platform `combined-99` release asset `earthplatform-combined-99.jar`)

Then run:

```sh
./gradlew jar
```

The jar is written to `build/libs/earthplatformdioramacompat-1.0.0.jar`.

## Credits and licenses

- Earth Platform is by pirut and licensed under LGPL-3.0-only.
- Diorama is by SunkenInTime and licensed under MIT.
- This compatibility mod is by Sepi and licensed under BSD-3-Clause; see [LICENSE](LICENSE). It does not bundle code from either mod.
