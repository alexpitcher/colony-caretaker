# Public release checklist

## Before publication

- [ ] Owner approves source and binary distribution terms; add the chosen licence file, update mod_license in gradle.properties and select the same licence on hosting platforms. Currently All Rights Reserved. No licence change is implied by this checklist.
- [ ] Review the complete repository and Git history for secrets, personal/server details, third-party assets and redistribution rights before making the repository public. Compile-only MineColonies dependency must not be bundled.
- [ ] Green CI on the exact release commit: JAR, mod metadata and SHA-256 verified. Inspect JAR contents for unexpected files.
- [ ] Test a fresh dedicated 1.21.1 server with Java 21, NeoForge 21.1.251 and MineColonies 1.1.1396-1.21.1-snapshot and its dependencies. Test a normal client without Caretaker installed.
- [ ] Test a copy of the existing deployment, including live config migration, existing forced-chunk tracking and uninstall. Audit any chunks previously force-loaded by older Caretaker releases.
- [ ] Test current stable MineColonies builds for 1.21.1 before claiming additional compatibility; publish only verified combinations.

## Runtime smoke tests (not yet run for 1.1.1)

- Fresh config: empty colony list, playerAccess NONE, stock hook empty. No unexpected chunk loads or non-operator creative commands.
- Select a colony: after at least one reconciliation, status shows it active, claims loaded and citizens working with no players. Expand claims, remove selection, then check ticket cleanup and persistence across a save/restart.
- Pre-force-load a claimed chunk via vanilla before selecting the colony; remove the colony and verify that pre-existing load survives. With two selected colonies sharing claims, remove one and verify shared chunks remain loaded until no selected colony needs them. Test distinct dimensions separately.
- With a non-operator account, test owner, manager and visitor against NONE, OWNER and MANAGERS; confirm a visitor cannot operate on another player's colony unless explicitly allowlisted. Verify operators/console retain admin access.
- On disposable colonies, exercise feed, cure, heal, building, research and menu operations, field changes and day progression. Confirm normal day progression with daylight enabled and no unintended world-time changes.
- Measure TPS/MSPT and memory against baseline with one and multiple colonies. Release notes must not promise a fixed capacity.
- Disable keep-alive before uninstall and verify the tracked vanilla forced chunks have been released.

## Package and publish (after approval)

1. Merge release prep and confirm CI and runtime checks.
2. Confirm gradle.properties version and changelog agree. Tag the exact tested commit v1.1.1. CI validates the tag and publishes the JAR/checksum on GitHub.
3. Create Modrinth and CurseForge projects under the chosen publisher account. Use the same tested JAR, version, licence and changelog; select NeoForge, Minecraft 1.21.1, required MineColonies dependency and server-side environment (client not required, where supported). Do not advertise other loaders or untested game versions.
4. Add approved original icon/screenshots, project source and issue tracker links. Verify a download from each host matches the GitHub checksum.
5. Keep ColdAisle scripts, configuration and private infrastructure out of the public distribution. Never include MineColonies or other dependency JARs.

## Listing copy

**Name:** Colony Caretaker

**Summary:** Keep MineColonies running when nobody is online, with server-side tools for colony owners and administrators.

**Description:** Colony Caretaker is a server-side MineColonies add-on for Minecraft 1.21.1 and NeoForge. Choose which colonies keep working while players are offline, automatically load their claimed chunks, and inspect their status. Optional caretaker commands help administrators and authorised colony owners manage citizen health, building orders, research, restaurant menus and farm fields. Colony days can progress even when the daylight cycle is frozen.

No client installation is required. No custom blocks or items are added. Keep-alive is opt-in. Non-operator commands must be enabled explicitly on new installations. Feeding, curing, healing and research commands offer creative assistance; research item costs are skipped. Automatic warehouse stocking requires separate external tooling and is not included.

Keeping colonies active consumes server resources. Back up your world, start with one colony and monitor server performance. Consult the README for installation, tested dependency versions, permissions and safe removal.

**Category suggestions:** Utility / server administration, with MineColonies integration.
