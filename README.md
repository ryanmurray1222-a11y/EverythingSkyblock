# Everything Skyblock (Minecraft 26.3, Fabric)

`/se` or `/everythingskyblock` opens the menu. Pets: hover in the Pets menu, P = fishing, O = foraging.

To release an update, raise `version` in build.gradle. The popup needs a public repository and a `main` branch.

To add a feature, implement `core/Module` (override `pages()` for a menu tab) and add it to the list in
`EverythingSkyblock.java`.
