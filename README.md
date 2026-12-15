# Colony Caretaker

A server-side [MineColonies](https://www.curseforge.com/minecraft/mc-mods/minecolonies) add-on for
NeoForge 1.21.1. It keeps chosen colonies running with nobody online and gives colony owners and
server operators commands to look after them.

Clients do not need it. It adds no blocks, items or network packets.

## Installation

1. Back up your world. Install Minecraft 1.21.1, NeoForge 21.1.x and MineColonies with its required dependencies on the dedicated server.
2. Download the matching release JAR from [GitHub Releases](https://github.com/alexpitcher/colony-caretaker/releases) and place it in the server's `mods/` directory. Do not install a second copy of the mod. Clients do not require Colony Caretaker.
3. Start the server once to generate the configuration. Find the colony ID with `/minecolonies colony list` as an operator.
4. Edit `<world>/serverconfig/colonycaretaker-server.toml`, adding only the colony IDs you intend to keep active. Use `/colonycaretaker status <colony>` to verify activity and chunk counts. Allow about 30 seconds for chunk reconciliation.
5. For player commands, explicitly opt in to `OWNER` or `MANAGERS` if desired. Operators can use the administrative commands without opting in.

### Compatibility

| Component | Supported target / tested baseline |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x; built against 21.1.251 |
| MineColonies | Built and previously tested against 1.1.1396-1.21.1-snapshot |
| Java | 21 |
| Environment | Dedicated server; client installation not required |

Other MineColonies versions and modpacks are not verified. ATM10 was the original deployment, not a required modpack. Back up and test on a copy before upgrading MineColonies or installing on an existing production world. Forge, Fabric and other Minecraft versions are not supported.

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
| `/caretaker field <x y z>` | Inspect an existing farm field; append `seed <item>`, `assign <hut x y z>`, `seed <item> assign <hut x y z>` or `unassign` to change it |
| `/caretaker stock` | Only if `stockHookFile` is set: writes a request for external tooling to fulfil |

**Who can use it:** operators always. Others are governed by `playerAccess`: `MANAGERS` (owner and
officers), `OWNER`, or `NONE` (default for new installations as of 1.1.1). Names listed in `extraPlayers` override the rank restriction, even with NONE, and may act on a colony they stand in. Leave this list empty unless you trust those players across colonies.

### `/colonycaretaker` for operators

The same operations for any colony by id, for the console and RCON:

```text
/colonycaretaker status|cure|heal|buildings <colony>
/colonycaretaker feed <colony> [<below> <to>]
/colonycaretaker build|upgrade <colony> <x y z>
/colonycaretaker research <colony> list | next [<max>] | start <id>
/colonycaretaker menu <colony> list | best
/colonycaretaker newday <colony>
/colonycaretaker field <colony> <x y z> [seed <item>] [assign <hut x y z> | unassign]
```

Replies start with `colonycaretaker:`, so scripts can parse them.

### Colony days and external integrations

With `doDaylightCycle` disabled, `advanceDayMinutes` advances the day of selected colonies without changing global world time. Set it to 0 to disable. The default 20 minutes approximates a normal Minecraft day. Operators can also advance an individual colony day manually.

The optional stock hook writes a request file (player name, colony ID and ISO timestamp) for a separate, trusted server-side process. It does not create items, deliver supplies, or run a periodic healing/feeding/research routine by itself. Configure the hook only when you have an external consumer; do not point it at unrelated files. The file is a single request slot, not a durable queue.

## Notes and limits

- Starting research through these commands skips its item cost. Researchers still do the normal
  timed work.
- `feed`, `cure` and `heal` are deliberate "creative" help for server owners. MineColonies'
  restaurant still does normal meals: citizens go and eat once they drop below 2.5 saturation.
- The keep-alive works by overriding `Colony#updateState` with a mixin set to `require = 0`. If a
  MineColonies update renames that method, the override is skipped with a log line and the server
  still starts.
- Kept-active colonies keep their chunks ticking. Large colonies or many selected colonies can significantly increase CPU and memory use. Start with one colony, monitor TPS/MSPT, and remove colonies from the list if necessary. There is no automatic chunk budget.
- Vanilla force-loading is a shared boolean rather than an independently owned ticket. Do not overlap manual or other mods' force-loads with Caretaker-managed chunks: existing external loads are respected by 1.1.1, but later changes to the same chunks cannot be independently attributed. Older versions could incorrectly record pre-existing loads as their own; audit existing forced chunks before upgrading.
- Before uninstalling, set `keepActiveColonies = []` with the mod still installed, wait for reconciliation, confirm the expected chunks are released (including relevant dimensions), and save the world. Removing the JAR first can leave persistent vanilla force-loads behind.
- The mixin uses MineColonies internals, including accessors for claims and colony days. A version mismatch may fail to start or disable functionality; a successful boot alone is not proof of compatibility.
- Built and tested against MineColonies `1.1.1396-1.21.1-snapshot` and NeoForge `21.1.251`.

## Configuration

`<world>/serverconfig/colonycaretaker-server.toml` (changes apply live):

```toml
[keepAlive]
keepActiveColonies = [] # opt in, e.g. [1]
forceLoadClaims = true
advanceDayMinutes = 20

[commands]
playerAccess = "NONE"
extraPlayers = []
feedTarget = 30.0
maxResearchInProgress = 4
stockHookFile = ""
```

Existing configuration files keep their explicit values when upgrading; review them rather than assuming the new defaults apply.

## Reporting problems

Include the mod version, Minecraft/NeoForge/MineColonies versions, server logs with secrets removed, the relevant config and reproduction steps. Use [GitHub Issues](https://github.com/alexpitcher/colony-caretaker/issues) once the tracker is public. Do not post private world files or credentials.

## Building

```sh
./gradlew build checksum      # build/libs/colonycaretaker-<version>.jar and .sha256
```

CI builds pull requests and pushes to main. Tagging `v<version>` publishes a GitHub release with the jar and its SHA-256.
