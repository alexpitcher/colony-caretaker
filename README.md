# Colony Caretaker

A server-side [MineColonies](https://www.curseforge.com/minecraft/mc-mods/minecolonies) add-on for
NeoForge 1.21.1. It keeps chosen colonies running with nobody online and gives colony owners and
server operators commands to look after them.

Clients do not need it. It adds no blocks, items or network packets.

## Features

### Keep colonies running offline

MineColonies only runs a colony's citizens, requests, research and builders while a player is
nearby. List colony ids in `keepActiveColonies` and those colonies keep working with nobody online:
citizens eat, builders build, couriers deliver and research progresses. With `forceLoadClaims`
enabled (the default), the colony's claimed chunks are force-loaded with the vanilla mechanism, so
citizens stay in the world. The mod tracks the chunks it forced and releases them when a colony is
removed from the list.

### `/caretaker` for colony owners

Run as a player, on the colony you own or are standing in.

| Command | What it does |
|---|---|
| `/caretaker status` | Citizens (and how many are in the world), sick, hungry, work orders, research in progress |
| `/caretaker feed` | Raises every citizen below `feedTarget` saturation to `feedTarget` |
| `/caretaker cure` | Cures sick citizens, as a successful golden-apple hand-feed does |
| `/caretaker heal` | Cure, plus restores full health to citizens currently in the world |
| `/caretaker buildings` | Every hut with its level and pending work order |
| `/caretaker build <x y z>` / `upgrade <x y z>` | What the hut window's Build/Upgrade button does, with all of MineColonies' checks |
| `/caretaker research [list]` | Research in progress and everything the university may start now |
| `/caretaker research next` | Starts the next available research, up to `maxResearchInProgress` running at once |
| `/caretaker research start <id>` | Starts one research, for example `minecolonies:combat/accuracy` |
| `/caretaker menu [list]` / `menu best` | Shows the restaurant menu, or sets it to the best MineColonies dishes (food tier, then nutrition) up to the menu's capacity |
| `/caretaker stock` | Only if `stockHookFile` is set: writes a request for external tooling to fulfil |

**Who can use it:** operators always. Others are governed by `playerAccess`: `MANAGERS` (owner and
officers, the default), `OWNER`, or `NONE`. Names listed in `extraPlayers` are always allowed.

### `/colonycaretaker` for operators

The same operations for any colony by id, for the console and RCON:

```text
/colonycaretaker status|cure|heal|buildings <colony>
/colonycaretaker feed <colony> [<below> <to>]
/colonycaretaker build|upgrade <colony> <x y z>
/colonycaretaker research <colony> list | next [<max>] | start <id>
/colonycaretaker menu <colony> list | best
```

Replies start with `colonycaretaker:`, so scripts can parse them.

## Notes and limits

- Starting research through these commands skips its item cost. Researchers still do the normal
  timed work.
- `feed`, `cure` and `heal` are deliberate "creative" help for server owners. MineColonies'
  restaurant still does normal meals: citizens go and eat once they drop below 2.5 saturation.
- The keep-alive works by overriding `Colony#updateState` with a mixin set to `require = 0`. If a
  MineColonies update renames that method, the override is skipped with a log line and the server
  still starts.
- Kept-active colonies keep their chunks ticking, which adds some server load. Measure it on your
  server.
- Built and tested against MineColonies `1.1.1396-1.21.1-snapshot` and NeoForge `21.1.251`.

## Configuration

`<world>/serverconfig/colonycaretaker-server.toml` (changes apply live):

```toml
[keepAlive]
keepActiveColonies = [1]
forceLoadClaims = true

[commands]
playerAccess = "MANAGERS"
extraPlayers = []
feedTarget = 30.0
maxResearchInProgress = 4
stockHookFile = ""
```

## Building

```sh
./gradlew build checksum      # build/libs/colonycaretaker-<version>.jar and .sha256
```

CI builds every push. Tagging `v<version>` publishes a GitHub release with the jar and its SHA-256.
