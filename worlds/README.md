# World templates

Every server group runs a map from `worlds/<group>`. A start replaces the world folder with a copy of the template,
so a restart also resets the map. `/map save` publishes the running world back into the template.
[Maps](../README.md#maps) in the main README describes `map.yml` and how a save works.

A level template keeps `level.dat` and shared world data at its root, and its overworld under
`dimensions/minecraft/overworld`. BedWars and TTT pool maps and archive exhibits store one dimension directly in their
`world/` directory. Region, entity and POI files go through Git LFS, so run `git lfs install` once before committing a
map.

Authors, sources and licences of the maps are in [CREDITS.md](../CREDITS.md#maps-and-worlds).

## Change a map

1. Run the server on its template: `./gradlew :paper:runServer -Pgame=<group>`, without `-Pgame` for the lobby
   ([One server on the host](../README.md#one-server-on-the-host)). The archive needs Compose, which mounts its
   exhibits.
2. Run `/build`, which lifts the block protection for you, and edit the map.
3. Place positions with the game's `/setup`, or edit the files under the template's `blockcraft/` where a game has no
   command for them.
4. Run `/map save`. An edit without it is gone at the next restart. As a player standing in the shared waiting world,
   the command publishes [the waiting island](#shared-waiting-island) instead.
5. Look at the result in the [3D viewer](../dev/map-inspector/README.md) and in a client. See
   [Gameplay checks](#gameplay-checks) for the lobby.
6. Commit the template like any other change.

## Add a map

- **A new server group:** import a world into `worlds/<group>` as below, or start from a template without a
  `level.dat`, which leaves the server's own world alone until the first `/map save`. The group also needs a service
  in `docker-compose.yml` that mounts the template.
- **A BedWars pool map:** see the end of [Importing an old 1.8 map](#importing-an-old-18-map).
- **A TTT pool map:** see [The maps](../paper/ttt/README.md#the-maps) in the TTT README.
- **A Zeitkapsel exhibit:** see [Zeitkapsel exhibits](#zeitkapsel-exhibits).

Then add the map's source and author to [CREDITS.md](../CREDITS.md#maps-and-worlds), or say there that they are not
recorded.

## Importing an old 1.8 map

`map-import` turns a world folder from an old server into a template in this layout, one command per map. Run it
from the repository root with Java 25:

```sh
./gradlew importMap -Psource=/path/to/OldWorld -PdryRun
./gradlew importMap -Psource=/path/to/OldWorld -Ptarget=worlds/<group>
```

The source is the old world folder with its `level.dat`. Both the pre-26.1 layout, with `region/` next to `level.dat`
as in 1.8, and the 26.x layout work. The task never changes the source. It works in `run/map-import` in three steps:

1. It copies the overworld and the map item pictures and switches structures off in the copy, so the finishing server
   adds no villages or temples.
2. It starts Paper 26.3 with a helper plugin that freezes the game and holds each stored chunk until Paper has
   converted it to status `full`. Nothing ticks while the game is frozen: water does not flow, sand does not fall, and
   mobs do not move.
3. It keeps the chunks the mode selects. Loose item entities are dropped. So is any entity the old world did not
   store, such as a mob the generator spawned. Everything else stays, including item frames, armor stands, and the
   map's animals.

`-PdryRun` only reports, and a run without it needs `-Ptarget`. The report prints the kept chunks grouped into areas,
each as a `-Pbounds` box, and the chunks that still hold scheduled block or fluid updates. The finished world is
reused while the source is unchanged, so a dry run and the real run convert only once. Delete `run/map-import/finished`
to convert again. A failed conversion leaves the target unchanged.

| Mode   | Keeps                                                                 | New chunks generate as                  |
|--------|-----------------------------------------------------------------------|-----------------------------------------|
| `flat` | chunks that differ from the superflat ground, its biome, or hold a block entity or entity | the same superflat ground |
| `void` | chunks with any block, block entity or entity                         | void                                    |
| `all`  | every chunk                                                           | the old generator, without structures   |

`flat` is the default for a superflat world. Other worlds need an explicit `-Pmode`. `void` suits maps built over
nothing, including those made with a void generator plugin. `all` suits natural terrain.
`-Pbounds=x1,z1,x2,z2;...` limits any mode to these block boxes, and `-Pmargin=<chunks>` widens them. Use bounds
when an old superflat generator built villages, because each village is a small separate area in the report. In
natural terrain, the bounds and margin decide how much original land stays around the build, and the old generator
regenerates terrain beyond them.

A dimension (`-Playout=dimension`) always uses `void`, because the server loads it over void: a superflat chunk left
out would be a hole, not ground. Trim it with `-Pbounds` instead.

When the target already holds a map, the task replaces its chunks and generator and keeps everything else, such as
`level.dat` with the spawn and the `blockcraft/` directory. A new target also receives `level.dat` and the map pictures.
A target without Paper's `data/paper` receives it, because Paper otherwise migrates the world at every start. Game
rules and other data the finishing server wrote stay in `run/map-import`.

A BedWars pool map is one dimension folder, `maps/<key>/world`. The key must use lowercase letters, digits, `_`,
`.`, or `-`:

```sh
./gradlew importMap -Psource=/path/to/Castle -Playout=dimension \
  -Ptarget=worlds/bedwars/blockcraft/BedWars/maps/castle/world
```

A dimension cannot hold map item pictures, so the report warns when the old world had them.

Afterwards:

- Look at the result before committing. A level template renders with
  `uv run dev/map-inspector/map_inspector.py --worlds run/map-import --maps template`. To walk it, run a server on
  the target, for example `./gradlew :paper:runServer -Pgame=<group>`.
- Check signs, heads, chests, item frames, and water that the report lists under scheduled updates.
  Paper's conversion also removes blocks that cannot stand where they are, such as an unsupported torch, and their
  drops do not enter the map. A legacy conversion can also drop `Silent` from armor stands and remove wall signs and
  banners attached to air, plants or beds.
- Old plugin data is not imported. Place spawns and locations again with the game's `/setup`, name the map in
  `blockcraft/map.yml`, and publish it with `/map save`. A BedWars pool map needs its `map.yml` before it can be
  voted. Use `/setup map <key> edit` to load the imported world and create an empty `map.yml`. Then use `spawn`,
  `bed`, `shop`, `spawner`, `spectator`, `border`, `name`, and `icon`. `info` lists missing settings, and `save`
  stores the world in the pool. After that, run `/map save`.

## Gameplay checks

Run these in a client after changing the lobby map or its setup data.

- The lobby warps, signs, shop NPC, and the jump landing. The shop has one villager and one current name card after
  startup and after a periodic NPC respawn.
- The gold-block BedWars navigator arrival, and a cast into the winter fishing hole in the pool beside the hay bales
  north of spawn.
- The lobby course from its start plate: the finish sign, best time, leaderboard, and first-completion achievement,
  which pays only once.
- Outside `/build`, right-click both sides of an ordinary sign. The editor must stay closed in survival and creative
  mode. Secret signs and status signs must still respond to their normal clicks.

## Lobby

### Editable team display

The lobby's team room has twelve existing head and sign pairs. Their positions and roster are in
[team-board.yml](lobby/blockcraft/Lobby/team-board.yml). Use Minecraft account names for skins. Additional slots need
existing player heads and signs at their configured block positions.

1. Edit the template's `blockcraft/Lobby/team-board.yml`.
2. Run `/teamboard check`, which validates the file without changing blocks.
3. Run `/teamboard apply`, which stops before editing if validation fails, and copies the file into the active map.
4. Run `/map save` to keep the rendered blocks with the template.

### Lobby activity setup

The [setup commands](../EASTER_EGGS.md#configure-the-lobby-map) let staff move the fishing area and check the map's
activities. The default `fireworks` coordinates in the Lobby plugin's configuration belong to another lobby, so firework
pads need new positions before they are used.

## Shared waiting island

`waiting-lobby/world` is the single editable source for every round-based game. KnockbackFFA has no waiting phase.
Each server copies the island into its own `blockcraft:waiting_lobby` dimension at startup. Players stay in their
game's queue, while the map and its decoration files are shared. The island comes from EmeraldRush's map.

Compose and the local Paper task set `BLOCKCRAFT_WAITING_TEMPLATE`. Without it, the games keep their own waiting
locations. `waiting-lobby/lobby.yml` holds the shared arrival, the CPS tester, the team selectors and their member
displays, and the `leaderboard` point. Edit that file for shared positions and restart the game servers, which read it
at startup. BedWars hides its `/setup lobby` commands while the shared template is active.

Run `/map save` as a player standing in the shared waiting world to publish that world back to the shared
template. From the main game world or console, the command still publishes the game's map. Restart the other
game servers to load the changed template. Publish from one builder server at a time.

`waiting-lobby/furniture.yml` and `lobby/blockcraft/scenery/furniture.yml` place the Nexo models. Their adjacent
`seasons.yml` files define real snow, ice, and seasonal block decorations. The original blocks return before map
publication and when the occasion ends. See [furniture setup](../nexo/README.md) for the licensed plugin staging and
model definitions.

## Imported Vanade maps

The `VanadeSicherung` backup supplies the lobby (Neue Lobby), Duell (Bucht, with its waiting lobby and arenas),
QuickSG (Mall) and EmeraldRush (Mine, from the old TradeWars plugin). Each keeps only the chunks its game uses. Beyond
them the world generates its old ground without structures: superflat for the lobby, QuickSG and EmeraldRush, and open
sea for Duell.

- The `legacy` directories, such as the old HolographicDisplays database in `lobby/blockcraft/legacy`, are reference
  data. The plugins do not load them.
- Duell's third SG arena, Bergwerk, points to `LobbyMap`, which the backup lacks. Its two locations stay in
  `duell/blockcraft/legacy/Duell/locations.yml`, so the arena stays out of the vote until someone supplies `LobbyMap`.
- The backup has no `DM1` through `DM4` locations for QuickSG. `/setup` still offers those keys, but the round does not
  read them.
- The plugin places EmeraldRush's emerald ore every round (`ores` in its `config.yml`), because the old plugin never
  reset the mine.

## Zombies and Sternenfront

Zombies ships the Außenposten arena as a saved template. The plugin can also generate the arena in a new empty world
([Zombies setup](../paper/zombies/README.md)). Its second map, Silo 7 in `worlds/silo7`, is generated by
`dev/mapgen/silo7.py` and saved by `dev/verify/verify.py map silo7`.

Sternenfront ships Wrack von Tessar as a saved template
([its maps](../paper/sternenfront/README.md#maps)). It keeps the far mesas behind the canyon
walls, which are part of the view.

These templates and BedWars' waiting island and arena maps keep only the chunks that hold blocks, and their generators
leave everything else empty. Silo 7 instead generates the flat sea it was built over.

## Zeitkapsel exhibits

The `archive` template holds an empty overworld: BedWars' `level.dat` and world generation settings without any
chunks, so the server generates nothing but void. The entrance hall is built in code. The exhibits live apart from it,
one directory each under `archive-exhibits/<key>/`. The server reads them in place and copies a world out only when
someone visits it, so old maps cost nothing until they are visited. [The Zeitkapsel README](../paper/archive/README.md)
describes the guide and notes.

```
archive-exhibits/neue_lobby/
  exhibit.yml
  world/          the old map as a dimension folder (region/, entities/, poi/, data/), like a BedWars pool map
```

```yaml
name: Neue Lobby
origin: Vanade                # the old server
year: 2018                    # optional; maps sort oldest first, undated last
category: Lobbys              # optional; defaults to Sonstiges in the guide
description: Die Lobby, mit der Vanade öffnete.
icon: grass_block             # the item the guide shows; paper when unknown
arrival: {x: -900.5, y: 31.0, z: 1579.5, yaw: -90.0}    # optional; else the world's spawn
checkpoints:
  - name: Teamraum
    description: Hier hingen die Köpfe des Teams.
    at: {x: -974.5, y: 27.0, z: 1645.5, yaw: 180.0, pitch: 10.0}
figures:                      # optional; who stood in the map, without what they did
  - name: Händler
    at: {x: 67.23, y: 63.0, z: 47.52, yaw: -127.27}
    skin: ewogICJ0aW1l...     # the signed textures property of the old profile
    signature: kEpcT3Br...
notes:                        # optional; notes that come with the map instead of the database
  - text: 'Der Händler kaufte und verkaufte Baublöcke (/shop blocks).'
    author: Aquitano
    date: 2026-10-31
    at: {x: 69.5, y: 63.0, z: 49.5, yaw: 156.1}    # where the reader stands and looks
```

To add an exhibit after importing an old map:

1. Import the map as a dimension folder with `./gradlew importMap -Psource=<old world> -Playout=dimension
   -Ptarget=worlds/archive-exhibits/<key>/world` (see "Importing an old 1.8 map"). The key may only hold a-z, 0-9,
   `_`, `.` and `-`.
2. Write `archive-exhibits/<key>/exhibit.yml` with at least `origin`. The guide leaves out a directory without
   `exhibit.yml` or `world/`; one with an invalid key or without `origin` is left out and named in the server log.
3. Start the archive server with `docker compose up -d archive`, because `exhibits.directory` is the `/exhibits` mount
   Compose provides. Travel to the exhibit and set its arrival and checkpoints with `/setup spawn` and
   `/setup point add <name>`. They land in `exhibit.yml` at once, and everything beyond the build stays void.
4. Commit the template.

Block edits inside an exhibit are not saved. The text in `exhibit.yml` shows as written, without MiniMessage tags.

A figure stands where `at` puts it, in the old skin and under the old name, while its exhibit is loaded. It does not
move, talk or open a shop, so notes tell what it once did. Citizens kept an NPC's skin in `plugins/Citizens/saves.yml`
as `textureRaw` and `signature`; those two are `skin` and `signature`.

A note in `exhibit.yml` hangs 1.5 blocks ahead of its `at` at eye height, so leave about two blocks of air above that
point for the text. The exhibit's menu lists these notes first and offers no delete for them. They change only in the
file, and a new server or an emptied database has them at once.

### Map pictures

A dimension cannot hold map item pictures, so the exhibits' pictures live in the archive level, in
`archive/data/minecraft/maps`. Adding only an exhibit folder does not install its pictures into a running level, so
restart the archive server with the template. Pictures taken from an old world need free IDs and remapped frame
references:

| IDs | Holds |
| --- | --- |
| up to 194 | referenced by older exhibits, with no picture file in the level |
| 195 to 714 | reserved for an exhibit kept outside this repository |
| 715 | Star Wars' unused picture, which none of its retained items references |
| 716 to 791 | the 2020 GommeHD lobby's 76 pictures, with 72 frame references |
| 11060 to 11063 | four frames of the 2020 GommeHD lobby, whose picture files are absent from the source |

The saved allocator reserves all of these IDs, so the next allocated map is 11064 and cannot fill a missing frame with
unrelated artwork.

## TTT

The TTT server's template is `worlds/ttt`: ClayMC's waiting island as its overworld and three imported maps in
`blockcraft/TTT/maps`, each with a `map.yml` ([TTT](../paper/ttt/README.md#the-maps)). The island was saved with
WorldDownloader on ClayMc.net in 2017 (`WorldDownloader.txt`). It is the lobby only without
`BLOCKCRAFT_WAITING_TEMPLATE`, since the round-based servers otherwise use the
[shared waiting island](#shared-waiting-island).

- `vineyard` is a valley ringed by stone mountains, with the tester in the building at its middle.
- `minecraft` is an island in a sea with a beach, a pond, rails and a nether portal, inside a wall of barriers.
- `raid` is a villa with a pool, a basketball court and a fountain in a roundabout, inside a ring of barriers. It had no
  tester and no ender chest, so a tester was built on the west lawn at `(-1063..-1059, 41..50, -1059..-1055)` and the
  chest at `(-996, 48, -1026)` became the ender chest.

Each tester is ClayMC's 3x3 iron room with a doorway in front, a glass lamp on each side of the doorway and a button on
the back wall. Below the floor is the traitor trap's pit, three blocks of air over lava. The trap's hidden button is a
stone button on an iron block in Vineyard, a wooden button on a quartz block in Minecraft, and on the outside of the back
wall in Raid. Each `map.yml` holds the positions, and every chest of a map is a loot chest.
