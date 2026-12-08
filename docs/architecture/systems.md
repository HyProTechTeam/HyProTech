
> **[🏠 Main README](../../README.md)** &nbsp;▸&nbsp; **[📚 Wiki Hub](../README.md)** &nbsp;▸&nbsp; **[🔧 Architecture Index](./README.md)**

### 🧠 Systems (code)

- **Core plugin**
  - Registers components/systems/interactions, custom pages, commands
  - Hooks into break/place for upgrade persistence  
  **Files:** `HyProTech.java`, `HyProTechCommand.java`

- **Energy**
  - `EnergyNodeComponent` types: `SOLAR`, `CABLE`, `BATTERY`, `MACHINE`, `FURNACE`
  - `EnergyNetworkSystem`: tick-based transfer, cable networks, node colors, side modes,
    solar output based on daylight, furnace consumption
  - Integration with **EnergyStorage API** (`EnergyNodeStorage`, `EnergyUnits`)  
  **Path:** `src/main/java/com/example/plugin/energy/*`

- **Item Transport**
  - `ItemNodeComponent`: modes, side configuration, filters, targets (`Input/Fuel/Output`)
  - `ItemNetworkSystem`: network building + transfer between containers / processing bench
  - Transfer rate per tier  
  **Path:** `src/main/java/com/example/plugin/item/*`

- **Machines**
  - `MachineSystem` + `MachineRegistry/Definition` + `MasterMachine`
  - Implemented machine: **Quarry**
    - mining area, energy consumption, drops, storage
    - `QuarryAreaManager` (visual border)
    - `MachineItemAccess`  
  **Path:** `src/main/java/com/example/plugin/machine/*`

- **Upgrades / Persistence**
  - `TieredIdUtil`, `UpgradePersistence` (break/place metadata, block swap, tiered drops)
  - Tier configs: **battery/solar/cable/quarry**  
  **Files:** `UpgradePersistence.java`, `*UpgradeConfig.java`, `QuarryConfig.java`

- **Interactions + UI**
  - **CableSideTool**: toggle side input/output
  - **CableNetworkUpgrade**: UI for upgrading networks
  - **OpenPoweredBench / OpenCustomUIWithWindows**
  - UI pages: Battery / Solar / Cable / Item Cable / Furnace / Quarry + HUD/tooltips  
  **Paths:** `src/main/java/com/example/plugin/interaction/*`, `src/main/java/com/example/plugin/ui/*`


> **[🏠 Main README](../../README.md)** &nbsp;▸&nbsp; **[📚 Wiki Hub](../README.md)** &nbsp;▸&nbsp; **[🔧 Architecture Index](./README.md)**