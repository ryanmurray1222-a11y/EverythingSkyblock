# Tidekit (Minecraft 26.3, Fabric)

SkyBlock trackers, solvers and helpers.

Commands: `/tk` (toggle modules), `/tk fishing` (settings; also `best`, `gear`, `sessions`, `reset`,
`pause`, `debug`, `anypet`), `/tk minions`, `/tk timer <minutes>`.

## Layout
- `core/` the Module interface and main menu
- `util/` config, prices, item IDs, screens
- `features/` trackers and calculators
- `solvers/`, `helpers/` one file per feature

## Add a feature
1. Make a class that implements `Module`.
2. Override what you need (`tick`, `chat`, `hud`, `commands`, `priceIds`).
3. Add it to the list in `Tidekit.java`.

## Build
Push to GitHub and download `tidekit-jar` from Actions, or run `gradle build` (JDK 25, Gradle 9.6.0).
