
> **[🏠 Main README](../../README.md)** &nbsp;▸&nbsp; **[📚 Wiki Hub](../README.md)**

## Modular Releases (For Server Admins & Modpack Authors)

While regular players should download the standard all-in-one build from CurseForge, **GitHub Releases** provide a modular distribution split into three lightweight packages. This allows server administrators and modpack creators to customize machine balance, ore generation, drops, and crafting recipes without modifying the core mod archive or dealing with external tweaking tools.

### Package Breakdown

* **`HyProTechCore-<version>.jar`** — The core Java logic, custom codecs, 3D models, textures, localization, and basic non-configurable items (such as plates and basic materials).
* **`HyProTechProto-<version>.zip`** — Configurable JSON prototypes for machines, generators, transfers, workbenches, custom plants, plant drops, and ore generation (`Ore_Gen`).
* **`HyProTechRecipes-<version>.zip`** — Configurable JSON crafting recipes and machine upgrade/downgrade requirements (`MachineUpgrades`).

### Load Order & Dependencies

To ensure custom codecs are registered before assets are parsed, the packages follow a strict one-way dependency chain:

1. **`HyProTechCore`** *(loads first — no required mod dependencies)*
2. **`HyProTechProto`** *(requires `HyProTechCore`)*
3. **`HyProTechRecipes`** *(requires `HyProTechCore` and `HyProTechProto`)*

### How to Customize

1. Download all three files from the latest [GitHub Release](https://github.com).
2. Unpack **`HyProTechProto`** and/or **`HyProTechRecipes`** and adjust any JSON values (energy rates, processing times, ore spawn weights, crafting ingredients, or upgrade tiers) to fit your server's progression.
3. Re-zip your modified folders (keeping `manifest.json` at the root of each archive) and place them alongside `HyProTechCore.jar` in your server's mods directory.
4. When a new version of **HyProTechCore** is released, you can update the core `.jar` independently without overwriting your custom balance or recipe packs (just make sure to update the `"Version"` dependency fields inside your custom `manifest.json` files if required).
   > **Note on Updating Prototypes & Recipes:** Because exact changelogs for newly added JSON files are not tracked separately, the easiest way to pull in new machines, items, or recipes after a mod update is to extract the updated **`HyProTechProto`** (and optionally **`HyProTechRecipes`**) archive directly over your customized files **without overwriting existing files** (skip existing files when prompted) so only newly added configs are merged in.




> **[🏠 Main README](../../README.md)** &nbsp;▸&nbsp; **[📚 Wiki Hub](../README.md)**
