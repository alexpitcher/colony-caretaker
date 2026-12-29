<div align="center">

# Colony Caretaker

**Keep your [MineColonies](https://www.curseforge.com/minecraft/mc-mods/minecolonies) colonies running while nobody is online.**

[![Build](https://github.com/alexpitcher/colony-caretaker/actions/workflows/build.yml/badge.svg)](https://github.com/alexpitcher/colony-caretaker/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/alexpitcher/colony-caretaker)](https://github.com/alexpitcher/colony-caretaker/releases/latest)
[![License: MIT](https://img.shields.io/github/license/alexpitcher/colony-caretaker)](LICENSE)
![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-62b47a)
![NeoForge 21.1.x](https://img.shields.io/badge/NeoForge-21.1.x-d98324)

</div>

A server-side add-on for NeoForge 1.21.1. It keeps the colonies you choose working with nobody
online, and gives colony owners and server operators commands to look after them.

- **Server only.** Clients don't need it. It adds no blocks, items or network packets.
- **Opt in per colony.** Nothing is kept active until you list its colony ID.
- **Look after colonies from chat or the console.** Feed, cure, heal, build, upgrade, research, set the restaurant menu and more.

![A MineColonies town with two wheat fields, seen from above](docs/images/colony.png)
*A 24-citizen test colony on a dedicated server running Colony Caretaker 1.1.1 with MineColonies 1.1.1396 on Minecraft 1.21.1. A script placed the buildings.*

![The status command's answer in chat](docs/images/status.png)
*`/colonycaretaker status` for a colony that is kept active.*

![The feed command's answer in chat](docs/images/feed.png)
*A colony owner without operator rights feeds hungry citizens. Their hunger was set for the picture.*

## Contents

- [Quick start](#quick-start)
- [Compatibility](#compatibility)
- [What it does](#what-it-does)
- [Commands](#commands)
- [Configuration](#configuration)
- [Limits and safety notes](#limits-and-safety-notes)
- [Uninstalling](#uninstalling)
- [Reporting problems](#reporting-problems)
- [Building](#building)

## Quick start

1. **Back up your world.**
2. Set up Minecraft 1.21.1, NeoForge 21.1.x and MineColonies (with its required dependencies) on a dedicated server.
3. Download the JAR from [Releases](https://github.com/alexpitcher/colony-caretaker/releases/latest) and put it in the server's `mods/` folder. Install one copy only.
4. Start the server once so it generates the config.
5. As an operator, find your colony's ID with `/minecolonies colony list`.
6. Add the ID to `<world>/serverconfig/colonycaretaker-server.toml`:

   ```toml
   [keepAlive]
   keepActiveColonies = [1]
   ```

7. Check it with `/colonycaretaker status <colony>`. Give it about 30 seconds to reconcile chunks.

Start with one colony and watch your TPS before adding more. See [Limits and safety notes](#limits-and-safety-notes).

## Compatibility

| Component | Target |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x (built against 21.1.251) |
| MineColonies | Built and tested against `1.1.1396-1.21.1-snapshot` |
| Java | 21 |
| Environment | Dedicated server. No client install needed. |

Other MineColonies versions and modpacks are untested. ATM10 was the original deployment, but it isn't required. Forge, Fabric and other Minecraft versions are not supported. Back up and test on a copy of your world before upgrading MineColonies or installing on a production world.

## What it does

### Keeps colonies running offline

MineColonies only runs a colony's citizens, requests, research and builders while a player is nearby. List a colony's ID in `keepActiveColonies` and it keeps working with nobody online: citizens eat, builders build, couriers deliver and research progresses.

With `forceLoadClaims` on (the default), the colony's claimed chunks are force-loaded with the vanilla mechanism so citizens stay in the world. The mod tracks the chunks it forced and releases them when you remove the colony from the list.

### Keeps colony days moving

MineColonies' "once per day" work, such as a farmer tending each field, stalls if the world's daylight cycle is off. With `doDaylightCycle` disabled, `advanceDayMinutes` (default 20, roughly one Minecraft day) advances the day for kept-active colonies without changing world time. Set it to `0` to turn this off. Operators can also advance one colony's day on demand with `newday`.

### Optional stock hook

If you set `stockHookFile`, `/caretaker stock` writes a request (player name, colony ID, ISO timestamp) for a separate, trusted server-side process to act on. The mod itself doesn't create items, deliver supplies or run any scheduled feed/heal/research routine. Use it only if you have something to read the file, and don't point it at unrelated files. It's a single request slot, not a queue.

## Commands

### `/caretaker`: for colony owners

Run as a player, for the colony you own or are standing in.

| Command | What it does |
| --- | --- |
| `/caretaker status` | Citizens (and how many are in the world), sick, hungry, work orders, research in progress |
| `/caretaker feed` | Raises every citizen below `feedTarget` saturation up to `feedTarget` |
| `/caretaker cure` | Cures sick citizens, as a successful golden-apple hand-feed would |
| `/caretaker heal` | Cure, plus full health for citizens currently in the world |
| `/caretaker buildings` | Every hut with its level and pending work order |
| `/caretaker build <x y z>` / `upgrade <x y z>` | Does what the hut window's Build/Upgrade button does, with all of MineColonies' checks |
| `/caretaker research [list]` | Research in progress and everything the university can start now |
| `/caretaker research next` | Starts the next available research, up to `maxResearchInProgress` at once |
| `/caretaker research start <id>` | Starts one research, e.g. `minecolonies:combat/accuracy` |
| `/caretaker menu [list]` / `menu best` | Shows the restaurant menu, or sets it to the best dishes (food tier, then nutrition) up to the menu's capacity |
| `/caretaker field <x y z>` | Inspects a farm field. Add `seed <item>`, `assign <hut x y z>`, both, or `unassign` to change it |
| `/caretaker stock` | Only if `stockHookFile` is set: writes a request for external tooling |

**Who can use it.** Operators always can. Everyone else is governed by `playerAccess`:

| Value | Who |
| --- | --- |
| `NONE` | Nobody but operators and `extraPlayers` (default for new installs as of 1.1.1) |
| `OWNER` | The colony owner |
| `MANAGERS` | The owner and officers |

Names in `extraPlayers` skip the rank check, even with `NONE`, and can act on a colony they're standing in. Keep that list empty unless you trust those players across all colonies.

### `/colonycaretaker`: for operators

The same operations for any colony by ID. Works from the console and RCON.

```text
/colonycaretaker status|cure|heal|buildings <colony>
/colonycaretaker feed <colony> [<below> <to>]
/colonycaretaker build|upgrade <colony> <x y z>
/colonycaretaker research <colony> list | next [<max>] | start <id>
/colonycaretaker menu <colony> list | best
/colonycaretaker newday <colony>
/colonycaretaker field <colony> <x y z> [seed <item>] [assign <hut x y z> | unassign]
```

Replies start with `colonycaretaker:` so scripts can parse them.

## Configuration

File: `<world>/serverconfig/colonycaretaker-server.toml`. Changes apply live.

```toml
[keepAlive]
keepActiveColonies = []     # colony IDs to keep active, e.g. [1, 4]
forceLoadClaims = true      # force-load the colony's claimed chunks
advanceDayMinutes = 20      # advance colony days when the daylight cycle is off; 0 = off

[commands]
playerAccess = "NONE"       # NONE | OWNER | MANAGERS
extraPlayers = []           # players who can use /caretaker regardless of rank
feedTarget = 30.0           # saturation that feed raises citizens to
maxResearchInProgress = 4   # cap for "research next"
stockHookFile = ""          # empty = stock hook off
```

Upgrading keeps any values already in your file. Review it rather than assuming new defaults applied.

## Limits and safety notes

- **Performance.** Kept-active colonies keep their chunks ticking, so large or many colonies can raise CPU and memory use noticeably. There is no automatic chunk budget. Start with one colony, watch TPS/MSPT, and remove colonies if needed.
- **Creative-style help.** `feed`, `cure` and `heal` are deliberate shortcuts for server owners. MineColonies' restaurant still works normally: citizens go and eat once they drop below 2.5 saturation.
- **Research skips item cost.** Starting research through these commands doesn't charge its items. Researchers still do the normal timed work.
- **Force-loading is shared.** Vanilla force-loading is a single on/off flag per chunk, not a per-mod ticket. Don't overlap manual or other mods' force-loads with Caretaker-managed chunks. As of 1.1.1, chunks that were already force-loaded are respected, but later changes to the same chunks can't be attributed to anyone. Older versions could wrongly record existing loads as their own, so audit your forced chunks before upgrading.
- **Depends on MineColonies internals.** Keep-alive overrides `Colony#updateState` with a mixin (`require = 0`) and uses accessors for claims and colony days. If a MineColonies update renames something, the override is skipped with a log line and the server still starts. A clean boot alone isn't proof the mod works, so check `/colonycaretaker status` after any update.

## Uninstalling

Don't just delete the JAR. Chunks the mod force-loaded would stay loaded.

1. With the mod still installed, set `keepActiveColonies = []`.
2. Wait for reconciliation and confirm the expected chunks are released, in every relevant dimension.
3. Save the world, then remove the JAR.

## Reporting problems

Open a [GitHub issue](https://github.com/alexpitcher/colony-caretaker/issues) and include:

- the mod, Minecraft, NeoForge and MineColonies versions;
- the relevant part of your config;
- server logs with any secrets removed;
- steps to reproduce.

Please don't post private world files or credentials.

## Building

```sh
./gradlew build checksum   # build/libs/colonycaretaker-<version>.jar and .jar.sha256
```

CI builds every pull request and push to `main`. Pushing a `v<version>` tag publishes a GitHub release with the JAR and its SHA-256. See the [changelog](CHANGELOG.md).

## License

[MIT](LICENSE)
