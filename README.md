# BlockcraftMC Plugins

Paper 26.3 and Velocity 4 plugins for the BlockcraftMC minigame network, ported from its Spigot 1.8.8 and BungeeCord
plugins of 2018 and 2019.

Other guides: [lobby activities](EASTER_EGGS.md), [world templates](worlds/README.md), [furniture](nexo/README.md),
[performance](dev/performance/README.md), [map inspector](dev/map-inspector/README.md) and [credits](CREDITS.md).

## Layout

| Path | What it is |
| --- | --- |
| `common/` | Database access, YAML config and messages, shared by Paper and Velocity plugins |
| `paper/api` | BlockcraftAPI: library plugin that owns the database pool, coins, menus and the shared game pieces |
| `paper/core` | BlockcraftCore: staff and utility commands, chat moderation enforcement |
| `paper/lobby` | Lobby: join items, navigator, cosmetics, premium shop, secrets |
| `paper/reports` | ReportsMenu: staff GUI over the reports table |
| `paper/statussigns` | StatusSigns: clickable server-status signs |
| [`paper/replay`](paper/replay/README.md) | BlockcraftReplay: bounded match recording and isolated playback |
| [`paper/archive`](paper/archive/README.md) | Zeitkapsel: old maps of earlier servers to walk through |
| `paper/<game>` | One plugin per game; see [Games](#games) |
| `velocity/system` | BlockcraftSystem: reports, moderation, parties, friends, routing and staff tools |
| `client/` | The Fabric client mod that Clone Wars needs; see [The client mod](#the-client-mod) |
| `client-protocol/` | The messages, heat and spread rules the client mod and Sternenfront share |
| `resourcepack/` | The client-side look; see [Resource pack](#resource-pack) |
| `waker/` | Starts and stops game servers for the proxy; see [Game servers on demand](#game-servers-on-demand) |
| `map-import/` | Turns an old world into a map template; see [Importing an old 1.8 map](worlds/README.md#importing-an-old-18-map) |
| `worlds/` | One map template per server group, restored at every start; see [Maps](#maps) |
| `dev/`, `prod/` | Config templates for the local dev network and the public host |
| `docker-compose.yml` | The local dev network: PostgreSQL, Velocity and one Paper server per game mode |
| `docker-compose.prod.yml` | The same network on a public host, layered over the first; see [Deploy](#deploy) |
| `docker-compose.hosted-db.yml` | A hosted PostgreSQL instead of the `postgres` service, layered over both; see [Database](#database) |

## Games

| Path | Generation | What it is |
| --- | --- | --- |
| `paper/quicksg` | Classic | QuickSG survival games |
| `paper/emeraldrush` | Classic | EmeraldRush minigame |
| [`paper/duell`](paper/duell/README.md) | Classic | Duell: single games, three-mode tours, ranked queue and direct challenges |
| [`paper/bedwars`](paper/bedwars/README.md) | Classic | BedWars, a port of rewi-bw |
| [`paper/cores`](paper/cores/README.md) | Classic | Cores: red against blue, two beacons each, after GommeHD's mode |
| [`paper/endergames`](paper/endergames/README.md) | Classic | EnderGames: kit survival games in a fresh random world, after GommeHD's mode |
| [`paper/knockbackffa`](paper/knockbackffa/README.md) | Classic | Knockback FFA: continuous arena, instant respawns and a shared rotating kit |
| [`paper/mlgrush`](paper/mlgrush/README.md) | Classic | MLG Rush: two players, knockback sticks, beds, first to five |
| [`paper/skywars`](paper/skywars/README.md) | Classic | SkyWars: everyone on their own island over the void, after GommeHD's mode |
| [`paper/ttt`](paper/ttt/README.md) | Classic | TTT, after GommeHD's mode |
| [`paper/sternenfront`](paper/sternenfront/README.md) | Next-Gen | Clone Wars: Republic versus Separatists conquest, played with the [client mod](#the-client-mod); in the navigator only with `blockcraft.lobby.preview` while it is tested |
| [`paper/ttt`](paper/ttt/README.md) | Next-Gen | TTT 2 (group `ttt2`): TTT with chores and sabotage; in the navigator only with `blockcraft.lobby.preview` while it is tested |
| [`paper/zombies`](paper/zombies/README.md) | Next-Gen | Solo or co-op Zombies survival |
| [`paper/story`](paper/story/README.md) | Core | The library plugin for co-op story games on BetonQuest; it plays nothing by itself |
| [`paper/storyexample`](paper/storyexample/README.md) | Example | The smallest story game on that core; only with `docker compose --profile story` |

## Build

Requires JDK 25. `mise install` picks it up from `mise.toml`; the Gradle toolchain downloads one otherwise.

```
./gradlew build
```

Deployable jars land in `<module>/build/libs/<module>-<version>.jar`, not the `-slim` one. Versions live in
`gradle/libs.versions.toml`. `stagePlugins` writes the server versions to `build/docker/runtime.env`, which Compose
loads for Paper and Velocity.

### Client versions

The proxy rejects clients older than `minecraft` in the catalog before login. Every Paper server runs
[ViaVersion](https://github.com/ViaVersion/ViaVersion), so newer clients join as well, as long as the proxy knows their
protocol. A new client version needs a ViaVersion release that supports it, `viaversion` bumped in the catalog and
`./gradlew stagePlugins` again. When the proxy does not know the version yet, it also needs newer `velocity-api` and
`velocity-build` values. Older clients are not supported. They would need ViaBackwards, compatible resource packs and
dialog fallbacks.

### The client mod

Clone Wars takes its shooting from a Fabric mod for Minecraft 26.3. `./gradlew :client:build`, or the whole build,
writes `client/build/libs/blockcraft-client-<version>.jar`, which carries `client-protocol` inside. A player installs:

- [Fabric Loader](https://fabricmc.net/use/installer/) at `fabric-loader` from `gradle/libs.versions.toml` or newer,
- [Fabric API](https://modrinth.com/mod/fabric-api) for 26.3 at `fabric-api` or newer, into the `mods` folder,
- the mod's jar, into the same folder.

The proxy lets a client switch to a group under `client-mod.groups` in its config only once the client has registered
the mod's channel, and tells it what to install otherwise. Every other server takes any client. The channels' names
carry the protocol's version (`blockcraft:v4/...`), so a change an older mod cannot read gets new channel names, and
players need the new jar before they can join again.

### The Paper image

Every Paper server runs `docker/paper`, which Compose builds from the Paper jar `stagePlugins` downloads for the
catalog's `minecraft` and `paper-api` build and checks against Paper's published checksum. The image runs Java 27, while
Gradle stays on Java 25. A Paper bump is a catalog change followed by the [update steps](#updating), whose `--build`
rebuilds the image. A server whose image is older than `runtime.env` refuses to start.

`docker/paper/start-paper` reads `EULA`, `MEMORY`, `JVM_XX_OPTS`, `JVM_OPTS`, `CREATE_CONSOLE_IN_PIPE`,
`STOP_DURATION`, `RCON_PASSWORD` and the server.properties settings it lists. It refuses to start with an itzg setting
it does not read, such as `VIEW_DISTANCE`. `rcon-cli` and `mc-send-to-console` are in the image.

Compose mounts the files every Paper server shares into `/config`: `dev/paper/config/paper-global.yml` (in production
`prod/paper-global.yml`) and `dev/paper/spigot.yml`. At every start, start-paper copies them into the server's `config/`
folder and fills each `${CFG_*}` placeholder from the environment. The services start Paper with
`--spigot-settings config/spigot.yml`, so Spigot reads its file there. That file turns off the console line Paper writes
when a named mob dies. Sternenfront's bots wrote hundreds of them a round.

## Run locally

### The whole network in Docker

```
./gradlew stagePlugins   # plugin jars into build/docker/
docker compose up -d     # PostgreSQL, Velocity on 25565, the waker and every Paper server
docker compose up -d postgres velocity lobby <game>   # or only what you need
```

Connect to `localhost:25565`. A Paper server takes 1G of heap, the lobby 512M, the replay server 768M and EnderGames
1536M, so prefer the subset on a small machine.

- `docker compose down` keeps the plugin data in its named volumes, and `docker compose down -v` starts over.
- After a code change, `./gradlew stagePlugins` and `docker compose restart <server>` pick up the new jars.
- `docker compose logs -f lobby` follows a server, and `docker compose exec lobby rcon-cli <command>` runs a command.
- On a fresh database, [import the ranks](#importing-the-ranks).
- In the lobby, `/createsign quicksg` while looking at a sign makes a status sign for that group, `/setspawn qsg` and
  friends place the navigator warps, and `/map save` keeps all of that.

To run a second instance of a game, copy its service under a new name with its own `/data` volume. Avoid `--scale`,
because the copies would share one volume and one world folder that every start overwrites.

### One server on the host

```
./gradlew stagePlugins          # stages the runtime settings Compose requires
docker compose up -d postgres   # PostgreSQL on localhost:5432, database/user/password "blockcraft"
./gradlew :paper:runServer      # Paper on 25566 with all Paper plugins + LuckPerms, announced as "lobby"
./gradlew :velocity:runVelocity # Velocity on 25565 with all Velocity plugins + LuckPerms
```

- `-Pgame=zombies` runs a game server instead of the lobby, with the map from `worlds/zombies` and its own run directory
  `run/paper-zombies`. A game server stops itself after every round, which also ends the Gradle task.
- `-Pplugins=core,lobby` limits the Paper run task to a subset. `BlockcraftAPI` is always included.
- The run directories under `run/` are seeded from `dev/`. The run tasks accept the Minecraft EULA on your behalf and drop
  `ranks.json.gz` next to LuckPerms. On a fresh database, run `lp import ranks --replace` and `lp user <name> parent set
  owner` in either console once.

The Docker network and the lobby run task share the database, announce a server called `lobby` and run the map in
`worlds/lobby`, so run one of them at a time.

## Deploy

### One host with Docker

`docker-compose.prod.yml` turns the dev network into the public one. PostgreSQL publishes no port, and the resource pack is
served on loopback for a web server in front of it. Players connect to the proxy's port 25565 directly. Minecraft is not
HTTP, so the DNS record players use has to point at the host itself, not at a web server or Cloudflare's proxy.

The host needs Docker, JDK 25 (`mise install`) and git-lfs. Without git-lfs, the maps arrive as pointer files.

```sh
git lfs install
git clone https://github.com/Aquitano/BlockcraftMC && cd BlockcraftMC
cp .env.example .env     # fill in the secrets
./gradlew stagePlugins
docker compose up -d
```

`.env.example` explains each variable. `.env` also sets `COMPOSE_FILE`, so every `docker compose` command in that
directory works on the production setup. That is why `.env` never belongs on a dev machine. The database runs in the
`postgres` container unless `.env` picks a [hosted one](#database).

After the first start, [import the ranks](#importing-the-ranks) and set the first owner. Every game runs around the clock
until you enable [game servers on demand](#game-servers-on-demand).

The lobby furniture needs the licensed Nexo jar, which stays outside git. Put its path in `BLOCKCRAFT_NEXO_JAR` or pass
`-PnexoJar=...` before every `stagePlugins`, or the servers start without furniture ([Nexo setup](nexo/README.md)).

With Caddy in front, the pack needs one site block (`RESOURCE_PACK_PORT` 8081, `RESOURCE_PACK_BASE_URL`
`https://mc.example.net/`), which forwards every archive path to the proxy:

```
mc.example.net {
	reverse_proxy 127.0.0.1:8081
}
```

The [pack rollout guide](resourcepack/SPLIT_PACK.md#production-rollout) describes staging a complete candidate with
`-PstageDirectory` before replacing deployed files.

### Updating

```sh
git pull
BLOCKCRAFT_BUILD=$(git rev-parse --short HEAD) ./gradlew stagePlugins
docker compose exec -T lobby rcon-cli list     # who the restart disconnects
docker compose up --build --no-start           # recreates every changed service, starts none
docker compose up -d postgres waker
docker compose up -d --no-deps --force-recreate velocity lobby replay
```

- With [game servers on demand](#game-servers-on-demand), a sleeping game starts with the new jars and image the next
  time a player wakes it. A plain `docker compose up -d` would start all of them at once and stall the lobby.
- `--no-start` still stops a running game whose service changed, round and all.
- With a hosted database, start only `waker`: naming `postgres` starts the container even though nothing uses it.
- Without on-demand, every game runs around the clock, so add the games to the last command.
- `BLOCKCRAFT_BUILD` puts the commit into the plugin versions, so the logs and `/serverinfo plugins` show which build runs.
- A `restart` keeps the image, environment and `x-logging` limits a container was created with. Only recreating it, as
  above, picks up changes to them. `--build` rebuilds [the Paper image](#the-paper-image) after a Paper bump.
- New and changed plugin defaults arrive with the jar. A renamed key needs its local override renamed by hand.
- A changed `luckperms/ranks.json` reaches the network only through [the rank import](#importing-the-ranks), which
  reads the `ranks.json.gz` that `stagePlugins` put next to LuckPerms.
- `/map save` writes into the checkout's `worlds/`, so a map edited on the host is committed from there.

Adding a game means a service in `docker-compose.yml` named like its group, an entry in `docker-compose.prod.yml`, and
the group in `x-on-demand-groups`.

### Database

Every plugin and LuckPerms share one PostgreSQL database. The proxy and every server bring all tables up to date at
start, from the migrations in `SharedSchema`. Production runs it in one of two places:

- The `postgres` container, as `.env.example` sets up. Its password is `DB_PASSWORD`.
- A hosted one such as Neon. Add `docker-compose.hosted-db.yml` to `COMPOSE_FILE` and set `DB_HOST`, `DB_NAME`,
  `DB_USER`, `DB_PASSWORD` and `DB_SSL_MODE=verify-full` in `.env`. The `postgres` container then never starts, and
  Compose hands the settings to every plugin (`BLOCKCRAFT_DB_*`) and to LuckPerms (`LUCKPERMS_DATA_*`).

For a hosted database:

- Give the plugins and LuckPerms the direct host, not Neon's `-pooler` one. Each plugin keeps one connection outside
  its pool that waits on LISTEN for changes, which a transaction-mode pooler does not pass on.
- Size the compute for the connections. With every service up the pools hold at most 150, as `docker-compose.yml`
  counts them. A pool closes a connection after a minute unused, so an idle network holds few and a quiet one none.
  Neon keeps 7 for itself, so 0.25 CU (105 left) fits an idle network and 0.5 CU (218) every pool at its maximum.
- Leave the database's time zone alone. pgjdbc starts every session in the JVM's zone, Europe/Berlin from `TZ` in
  `docker-compose.yml`, so calendar days such as the daily greeting cap count in Berlin either way.

[dev/postgres](dev/postgres/README.md) copies a MariaDB database from before the switch into either of them.

### Quiet mode

Neon suspends its compute after five minutes without a statement or a new login, and bills no compute time while it
is suspended. So that it can suspend while nobody plays, a process with no players for `quiet-after-seconds` (60, in
`network.yml`) goes quiet until the next player arrives. `0` keeps every process active.

- Its timers skip their database work, and its notification listener closes its connection and stops reconnecting.
- A Paper server writes one last heartbeat marked quiet and no more. The proxy keeps routing to it and confirms it with
  a status ping every `discovery.stale-seconds`, dropping it while it does not answer.
- The plugins' pools close a connection after a minute unused. LuckPerms sends its updates as plugin messages instead
  of over a LISTEN connection, and its pools no longer replace an idle connection with a new login every 30 minutes.
- The proxy stays active while a [game on demand](#game-servers-on-demand) is awake, so it can put it to sleep.
- A quiet proxy shows a random line in the server list instead of greeting a returning player by name, since server
  lists ping it around the clock.

The first authenticated login wakes the proxy. It reads `bc_servers` before it picks the player's server, which waits
for Neon to resume the compute, and each Paper server wakes as a player arrives and reloads LuckPerms' groups. Only the
proxy's daily purge of old address hashes still wakes the database, once a day.

Each process logs `Nobody online, leaving the database alone` when it goes quiet and `Someone joined` when it wakes.
On Neon, the compute shows as Idle in the console about six minutes after the last player left, or after the last game
on demand went to sleep. While the compute is awake, this lists the open connections:

```sql
SELECT application_name, state, state_change FROM pg_stat_activity WHERE datname = current_database();
```

A plugin's connections carry its pool's name, `BlockcraftAPI` on a Paper server and `BlockcraftSystem` on the proxy,
with ` listener` added for the notification connection. Once the network is quiet, only your own session remains.

### Alt detection secret

Alt detection stores login addresses only as an HMAC-SHA256 under a secret the proxy generates once into
`plugins/blockcraft-system/address-secret`. Several proxies sharing one database must hash alike, so give them all the
same `BLOCKCRAFT_ADDRESS_SECRET`, which then replaces the file. Changing the secret unlinks every stored hash.

### Without containers

1. Copy the jars from `build/libs` plus LuckPerms into `plugins/` of the respective server.
2. Configure the `database` section of `plugins/BlockcraftAPI/config.yml` (Paper) and of the Velocity plugin's
   `config.yml`.
3. Put the four `blockcraft-*.zip` archives from `resourcepack/build/split` next to the proxy plugin's config, with
   `resource-pack.base-url` reachable from the internet.
4. Point LuckPerms on every server at the same database (`storage-method` and `data` in its `config.yml`).
5. [Import the ranks](#importing-the-ranks).
6. Point the Paper servers at the proxy with modern forwarding. They register themselves with it.
7. Start every server and the proxy with `-Duser.language.format=de -Duser.country.format=DE`, as `docker-compose.yml`
   and the run tasks do. Without it, numbers in messages read `49,500` instead of `49.500`.

### Environment variables

In containers, these replace the config edits.

| Variable | Replaces |
| --- | --- |
| `BLOCKCRAFT_DB_HOST`, `_PORT`, `_NAME`, `_USER`, `_PASSWORD`, `_SSL_MODE` | The `database` section of every Blockcraft plugin |
| `BLOCKCRAFT_NETWORK_<KEY>` | An entry of `network.yml`'s `network` section, such as `BLOCKCRAFT_NETWORK_IP` for `<ip>` |
| `BLOCKCRAFT_SERVER_NAME`, `_GROUP`, `_HOST` | What a server announces; see [Server discovery and groups](#server-discovery-and-groups) |
| `BLOCKCRAFT_WORLD_TEMPLATE` | `world.template`; see [Maps](#maps) |
| `BLOCKCRAFT_WAITING_TEMPLATE` | `waiting-lobby.template`, the [shared waiting island](worlds/README.md#shared-waiting-island) |
| `BLOCKCRAFT_REPLAY_DIRECTORY` | Where recordings are stored |
| `BLOCKCRAFT_TTT_MODE` | `tasks` makes a TTT server play TTT 2 |
| `BLOCKCRAFT_STORY_WORLDS` | Where a story game finds its [chapter worlds](paper/story/README.md#a-world-for-each-chapter), instead of its map bundle |
| `BLOCKCRAFT_RESOURCE_PACK_BASE_URL` | The proxy's `resource-pack.base-url` |
| `BLOCKCRAFT_WAKER_TOKEN` | The proxy's `on-demand.token` |
| `BLOCKCRAFT_ON_DEMAND_GROUPS` | Names the groups the proxy starts on demand; it has no config key |
| `BLOCKCRAFT_ALERTS_WEBHOOK_URL` | The proxy's `alerts.webhook-url`; the compose files do not pass it |
| `BLOCKCRAFT_ADDRESS_SECRET` | The proxy's [`address-secret` file](#alt-detection-secret) |

LuckPerms reads `LUCKPERMS_STORAGE_METHOD`, `LUCKPERMS_DATA_ADDRESS` and friends itself; `docker-compose.yml` shows the
full set.

## Maps

A map is one folder: the world plus a `blockcraft/` directory inside it, where every plugin keeps what belongs to the
map (`blockcraft/<Plugin>/locations.yml`, `blockcraft/StatusSigns/signs.yml`). `blockcraft/map.yml` holds its `name` and
`builders`; without one, the map is called after its template directory.

Every server group has a template directory, `worlds/<group>`, mounted into the container and named by
`BLOCKCRAFT_WORLD_TEMPLATE` or `world.template` in `plugins/BlockcraftAPI/config.yml`. BlockcraftAPI replaces the world
folder with a copy of the template before Paper loads it, so a restart resets the map. A template without a `level.dat`
is left alone and the server keeps whatever world it has, which is how a map is made in the first place. No template at
all means a plain persistent world.

Zombies and Sternenfront name several templates, separated by commas. The first is the main world, which the bootstrap
restores and `/map save` publishes. At startup the game copies each listed map's overworld and `blockcraft/` into a world of
its own. The lobby votes among them, and the round plays the copy of the winner.

[Change a map](worlds/README.md#change-a-map) and [importing an old 1.8 map](worlds/README.md#importing-an-old-18-map) have
the steps. `/build` needs `blockcraft.build`, and `/map save` needs `blockcraft.map`.

- Every map edit, a `/setup` included, is gone at the next restart unless `/map save` published it.
- The running server publishes its own copy of `map.yml` too, so edit that file in the template and restart rather than
  while the server runs.
- A save that fails halfway leaves the template as it was.

## Ranks

Ranks and permissions are handled by [LuckPerms](https://luckperms.net) on both platforms. The proxy and every Paper
server must share one LuckPerms database, otherwise a rank set on one side is unknown on the other.
`luckperms/ranks.json` is a LuckPerms export with the groups the plugins expect. A group's prefix carries the name
colour, so it ends in a colour code. Its `badge` meta is a glyph of the resource pack's font from U+E300 onwards.

`premium` inherits `default`. `youtuber`, `supporter` and `dev` inherit `premium`, `moderator` inherits `supporter`, `admin`
inherits `dev`, and `owner` inherits `admin`. `dev` holds every `blockcraft.*` and `velocity.command.*` permission except
`/rank` and the rank bypass, so dev and admin act only on players below them, `/sudo` included. `admin` adds `/rank`,
and `owner` adds `*`. Only the owner and the console change LuckPerms itself. The file lists the rest.

Some groups hold nodes that look odd on purpose:

- `default` negates `minecraft.command.msg`, `minecraft.command.teammsg` and `minecraft.command.me`. Paper grants these
  vanilla chat commands, with their `tell`, `w` and `tm` aliases, to every player, and they reach the chat without
  passing the mute check or the chat filter. Every other group inherits the negation. The proxy's `/msg`, `/tell` and
  `/w` remain.
- `dev` grants `velocity.command.server` by name. `default` closes `/server` to players, and LuckPerms lets such an
  exact node win over any wildcard, so `velocity.command.*` alone would not reopen it for staff.
- `owner` grants `blockcraft.core.bypass-rank` and `blockcraft.system.bypass-rank` by name, because the exact denials it
  inherits from `dev` would win over its `*` in the same way.

`velocity.command.glist` stays closed to players, because Velocity's own list would show nicked players' real names and
vanished staff.

`/rank <name> <group>` replaces every group a player had, except `premium` bought in the lobby shop when the new group
lacks it. Staff change only players and groups below them by group weight, so the first owner is set from a console.

### Importing the ranks

Import the file into every LuckPerms database, and again after every change to it. In Docker, LuckPerms answers only on
the real console, so run this and read the replies in the log. The third line is only for a fresh database.

```
docker compose exec -u 1000 lobby mc-send-to-console lp import ranks --replace
docker compose exec -u 1000 lobby mc-send-to-console lp networksync
docker compose exec -u 1000 lobby mc-send-to-console lp user <name> parent set owner
```

Without containers, run `gzip -k luckperms/ranks.json`, copy the `.gz` into LuckPerms' data folder and run
`/lp import ranks --replace`.

- The import does not notify the other servers. Without `networksync`, the proxy keeps the groups it loaded at startup.
  On a fresh database those are empty, so every permission check there fails, which also hides all tab completion.
- LuckPerms passes `networksync` and other group or track changes on as plugin messages through online players, so with
  nobody online they reach no other server. Each server then reads the groups when it wakes from quiet mode or starts,
  or at once with `lp sync` (`lpv sync` on the proxy). A player's own rank, as `/rank` sets it, still applies, because
  LuckPerms reads a player's data when they join.
- A player who is online while their rank changes has to rejoin before the client shows completions again.
- `--replace` makes each group's permissions the file's and leaves players' groups alone. A permission set by hand in
  game is gone after the next import unless it is in the file. Without `--replace`, LuckPerms only adds, so a node
  removed from the file stays live.

## Config and messages

Every plugin ships a `messages.yml` (MiniMessage, German by default) and a `config.yml` inside its jar, and never writes
either to its data folder. A file of the same name there holds only the keys an operator changed. Every other key
follows the bundled default of the running version, so an update brings its new texts and settings along.

What the proxy and the Paper servers must agree on lives in `common`'s `network.yml`, which both jars bundle: the
`network` addresses, the colour `palette`, the `calendar`, the ranked `elo` and `quiet-after-seconds`. Change it
there. A `network.yml` in BlockcraftSystem's or BlockcraftAPI's data folder overrides keys for that plugin only, so on
its own it splits the network.

## Server discovery and groups

The proxy keeps no server list. Every Paper server writes a heartbeat row to `bc_servers`, and BlockcraftSystem registers
each server with a fresh heartbeat or a [quiet](#quiet-mode) one and drops those that went stale (`discovery` in its
`config.yml`). `[servers]` in `velocity.toml` stays empty, and servers listed there anyway keep their static address.

A server announces itself as `BLOCKCRAFT_SERVER_NAME`, falling back to `HOSTNAME` (the container name), in group
`BLOCKCRAFT_SERVER_GROUP`, falling back to its name, at `BLOCKCRAFT_SERVER_HOST`, falling back to the address of the
interface that reaches the database, on its `server-port`. Set the variables when several servers share a host or the
proxy reaches them through another address.

- A Paper server that cannot reach the database within a minute of starting shuts itself down, so the container's
  restart policy tries again. The proxy does the same.
- No heartbeat can be written while the database is unreachable, so after a failed read the proxy keeps the servers it
  listed until `stale-seconds` after reads succeed again, unless a server deleted its row on a clean shutdown.
- If discovery cannot refresh its data for `discovery.max-snapshot-age-seconds`, the proxy stops new joins to discovered
  servers until a poll succeeds. Current connections stay.

Players join groups, not servers: games fill the fullest open instance, and lobbies take the emptiest. The proxy also
counts a seat for everyone on the way and writes the count to the row's `occupancy` column, so status signs and the
navigator stop inviting players when the last seat is taken.

BlockcraftSystem records incidents in `incidents/incidents-<UTC date>.log` in its data directory and keeps
`alerts.incident-days` days of them. An incident is a missing lobby, lag above `alerts.lag-mspt`, the recovery from
either, a failed waker call, a server gone without a clean shutdown, the host short of memory or disk space, or a Grim
check flagging several players at once. Each line reads `<UTC time> <KIND> <server> <detail>`. With `alerts.webhook-url` set, each
incident is also posted to that Discord webhook.

### Game servers on demand

Off by default. With `on-demand.enabled`, only the proxy, PostgreSQL and the lobby need to run around the clock. A player
who wants into a sleeping group starts it and is sent once its server is up, about a minute later. A round in progress is
never stopped.

`docker-compose.yml` lists the groups once, in `x-on-demand-groups`, and hands the list to the proxy as
`BLOCKCRAFT_ON_DEMAND_GROUPS` and to the waker as `WAKER_SERVICES`. Set `ON_DEMAND_GROUPS` in `.env` to choose a
different comma-separated list, then recreate the proxy and the waker.

The proxy decides, and the `waker` service carries it out. The waker is the only service with the Docker socket, which is
root on the host, so it publishes no port, wants the bearer token `WAKER_TOKEN` and starts or stops only the on-demand
groups' services. It only starts existing containers, which `docker compose up -d` creates. It finds them through the
Compose project `COMPOSE_PROJECT_NAME`, by default `blockcraftmc`, so set that when the checkout's directory has another
name.

To enable it on the host:

1. Generate a token with `openssl rand -hex 24` and put it into `.env` as `WAKER_TOKEN`. The proxy reads it as
   `BLOCKCRAFT_WAKER_TOKEN`. An empty token keeps the waker from starting at all.
2. Run `./gradlew stagePlugins`, then `docker compose --profile ondemand up -d waker`.
3. Set `on-demand.enabled: true` in the proxy's `config.yml` in its data volume and recreate the proxy with
   `docker compose up -d velocity`. A `restart` keeps the environment it started with, without the token.

`docker compose stop <game>` puts a game to sleep by hand, and the next click wakes it.

## Moderation on the proxy

`/team help` lists every command on that server that the player may run. The console and `rcon-cli` run every core command
that names a target.

- `/tempban` and `/tempmute` take one word (`16d`, `12h`, `30m`), at most five years. A permanent punishment comes from
  `/strafe`, whose catalogue lives in the proxy's `config.yml`.
- `/msg`, `/r` and `/pc` pass the same word and advertisement filter on the proxy. Core and the proxy each read their own
  `chat-filter.yml`, written from the lists in `common` on the first start, so a local edit applies to one side only.

## Anticheat

[GrimAC](https://grim.ac) runs on every Paper server and not on the proxy. Its punishments only alert, so no violation
kicks or bans anyone, and staff decide with the usual tools. Grim still pulls a player back from a move it rejects,
cancels hits past its own limit, and disconnects a client that stops answering it or floods packets.

`grim/punishments.yml` and `grim/config.yml` are staged into `plugins/GrimAC` at every start, so an edit in a container
is gone after the next one. The config is Grim's bundled default except that TimerLimit never sets anyone back: a
server that stalls past about a second takes the packets that queued meanwhile at once, and TimerLimit then flags every
player (Grim issue #3044), which rubberbanded players after every freeze of the swapping host. BlockcraftCore turns
its `[staff] %vl%` lines into one staff notice on the whole network for everyone with
`blockcraft.core.anticheat.notify`.

`owner` negates `grim.alerts`, `grim.exempt`, `grim.disabled`, `grim.nosetback` and `grim.nomodifypacket`, and the
per-check `grim.exempt.*`, `grim.nosetback.*` and `grim.nomodifypacket.*`, because `*` would grant them. LuckPerms
prefers the most specific wildcard, so these win over `*`, and every rank is flagged and set back alike. The network's
own knockback, spectator and staff flight, `/speed` and teleports need no exemptions, because Grim predicts them.

To update Grim, change both `grimac` in `gradle/libs.versions.toml` and the Modrinth version id in `build.gradle.kts`'s
`downloadGrimAC`, then run `./gradlew stagePlugins` and restart the game servers. Core compiles against that same jar,
so a change in Grim's API shows up as a build error. When the new jar's `config/en.yml` has a higher `config-version`,
copy it over `grim/config.yml`, keep the header and add `setbackvl: -1` under `TimerLimit` again: Grim replaces an older
config with its own default and drops keys that default lacks, which would bring the setbacks back.

## Shared modules and upgrades

**Deploy the Paper and Velocity jars together.** Every `blockcraft:main` message starts with a protocol version byte,
and a side drops and logs a message whose version differs from its own, so jars from different builds ignore each other
on that channel. A request on `blockcraft:operations` that the proxy does not answer times out on the backend and is not
retried, because it may already have reached storage.

**Migrations.** Shared tables come from ordered migrations in `SharedSchema`, recorded in `bc_schema_migrations`. A
checksum rejects an edited migration, so new ones are only ever appended.

## Tests

`./gradlew build` runs the unit tests. With `BLOCKCRAFT_TEST_DB_PORT` set it also runs the PostgreSQL integration tests,
as CI does. Locally, point it at a disposable PostgreSQL:

```sh
docker run -d --name bcpg-test -e POSTGRES_PASSWORD=blockcraft-test -p 127.0.0.1:55432:5432 postgres:18-alpine
BLOCKCRAFT_TEST_DB_PORT=55432 BLOCKCRAFT_TEST_DB_PASSWORD=blockcraft-test ./gradlew build
```

The tests connect as `postgres`, create a fresh `bc_test_*` database per test and drop only those.

## Server list

The icon is `server-icon.png` in BlockcraftSystem's data folder, and any 64x64 PNG replaces it. The MOTD's greeting
needs the player's `server-list-greeting` setting, off by default, and friend counts need `server-list.show-friends`.

## Resource pack

`resourcepack/src` holds the accepted client assets. `stagePlugins` packages the two
[pack layers](resourcepack/SPLIT_PACK.md) next to the proxy plugin. The lobby and ordinary games receive base, so moving
between them loads nothing, and Sternenfront and story games add Star Wars. Replays receive their recorded game's
layers. `resource-pack.groups` in the proxy's `config.yml` holds this mapping. The proxy hashes and serves each
`blockcraft-<name>.zip` at startup at `resource-pack.base-url` plus that file name. Changed layers need staging and a
proxy restart.

The pack is required. A joining player stays on the loading screen until the client reports every selected layer
applied, and declining it, failing or exceeding `resource-pack.wait-seconds` disconnects the client. A missing ZIP or a
failed HTTP listener also blocks entry.

To regenerate the assets after changing the art generators, adding an icon or model, or updating Minecraft, install
Python 3, uv and FFmpeg and run the command below. Normal builds package the checked-in assets.

```sh
./gradlew :resourcepack:regenerate
```

A new `PackModel` also needs `:paper:api:packOverrides -PclientJar=<jar>`, with a client jar matching `minecraft` in
`gradle/libs.versions.toml`; the map inspector caches one in `run/map-inspector/data`.

[`resourcepack/README.md`](resourcepack/README.md) has the client's constraints and how to make a model.
