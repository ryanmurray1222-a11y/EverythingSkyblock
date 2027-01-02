# Everything Skyblock (Minecraft 26.3, Fabric)

`/se` or `/everythingskyblock` opens the menu. Pets: hover in the Pets menu, P = fishing, O = foraging, I = mining.

`/se gui` moves and resizes trackers (drag, then scroll to resize). Keys are under Options > Controls > Key Binds.
Open your inventory to pause, reset, or click an item off a tracker. Corpse loot tables are in
`src/main/resources/corpses.txt`.

Mining is in `io/github/miningcomms` (`/comms`, `/nav`) and upgrades in `dev/skyupgrade` (U or `/se upgrades`). Skills and
routes for upgrades are in `src/main/resources/assets/skyupgrade`. Keep `THIRD_PARTY.md`, `LICENSE.txt` and
`THIRD_PARTY_LICENSES.txt` in the resources: the data in them has to be credited.

Kuudra is in `features/kuudra` (`/se kuudra`): it finds crates, piles and Kuudra by itself, and players save
their own spots with `/se kuudra mark`. What each role does and buys is in `Role.java`.

Enchant max levels for the rainbow colour are in `enchants.txt`, Enigma Soul spots (from the Hypixel SkyBlock Wiki) in
`enigma_souls.txt`, and short warp commands at the top of `features/commands/ShortcutModule.java`.

`/se debug menu` copies the last menu you opened, for bug reports. `/se debug menus` copies the last eight.

Essence shop prices are in `essence_shops.txt` (from the NotEnoughUpdates item repository). Forge and crafting recipes are in
`bazaarhelper/forge.json` and `recipes.json`, from the same place. Bazaar and auction prices come from Hypixel's public API.
`binscout/AuctionData.java` keeps the auction list up to date and records sales in `binscout_sales.json`.

Dungeon rooms, secrets, routes and Water Board times are recorded while you play, in `config/everythingsb_rooms.json`. Copy that file over
`src/main/resources/everythingsb_rooms.json` to ship what you've recorded with the mod.

To release an update, raise `version` in build.gradle. The popup needs a public repository and a `main` branch.

To add a feature, implement `core/Module` (override `pages()` for a menu tab) and add it to the list in
`EverythingSkyblock.java`.
