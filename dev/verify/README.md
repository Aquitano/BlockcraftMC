# Verify

Plays the game with a real Minecraft 26.3 client, so a change can be seen and measured without a person at the keyboard.
It starts its own network in the Docker project `bcverify`: PostgreSQL, Velocity and a Sternenfront server from
`build/docker`, and the client on a virtual display with Mesa's software renderer. Nothing touches a production service,
and nothing is published beyond the loopback control port.

```sh
./gradlew stagePlugins
dev/verify/verify.py up          # first start downloads Minecraft; back once the proxy and the game server answer
dev/verify/verify.py join        # into the world, resource pack applied, operator rights given
dev/verify/verify.py round       # /start, skip the intro, on the field; --watch-intro keeps it
dev/verify/verify.py scenario fight
dev/verify/verify.py down        # -v also deletes the database and the download cache
```

After `stagePlugins`, `restart` restarts the game server and `join` reconnects. `restart client` or `restart velocity`
picks up a changed mod or a new resource pack. `up` and `restart` return once what they started answers pings.

Sternenfront's blasters fire only through the Blockcraft client mod. Copy `client/build/libs/blockcraft-client-*.jar`
into `dev/verify/client-mod/run/mods` and `restart client` before a scenario that shoots. Without it the client stays
vanilla, which is how to see the proxy refuse a client without the mod. The mod and the server log each life's shots
and refusals.

`VERIFY_GAME=story` runs the story core's example game (`paper/storyexample`) instead of Sternenfront for every command,
`VERIFY_GAME=zombies` runs Zombies, and `VERIFY_GAME=lobby` the network's lobby. `down` the other one first, since each
takes the proxy's first-join route. The scenarios are written for the games; on the lobby use the single commands.

`VERIFY_PROJECT` names the Docker project (default `bcverify`), so a second rig can run beside the first with its own
`VERIFY_PORT`. `VERIFY_PACK_BASE_URL` overrides the address the proxy offers the resource pack archives under, for a
client outside Docker.

## Host load

Every container has a hard ceiling and an eighth of a live container's CPU weight, so the live servers get the CPU first:

| Service | CPUs | Memory |
|---|---|---|
| client | 2.5 (`VERIFY_CLIENT_CPUS`) | 4500 MB |
| game server | 1.5 (`VERIFY_SERVER_CPUS`) | 2000 MB, the lobby 1280 MB |
| proxy | 0.5 | 700 MB |
| database | 0.5 | 400 MB |

That is up to 5 cores and 7.6 GB. None of it may swap, so on a host short of memory the kernel swaps the live servers
out instead. On the 16 GB live host, a 10-minute session moved about 4 GB of other processes to swap. The ceilings bound
that and do not remove it. Stop the rig with `down` when it is not in use, keep a session on the live host to a few
scenarios, and watch `docker compose logs --since 2m lobby` there for "has not responded".

## Scenarios

Each scenario reaches the state it needs itself, writes a folder under `dev/verify/client-mod/run/screenshots` and prints
a short summary with that folder's path. The folder holds `report.json`, its frames and `contact.jpg`. Read that image
first and open a full frame only where it shows something.

- `fight` stands beside an enemy and shoots: sounds, lowest health, every title and marker and chat line, HUD width range.
- `fire` clicks the trigger and photographs the shooter's own view.
- `scales` covers common windows and GUI scales and reports what overflows; `--full` covers every combination.
- `menus` photographs the deploy menu at each common scale.
- `bodies` watches an enemy's rig from close by and fails if the client could not load its torso model.
- `tour` flies a spectator over the spots the map's author set.
- `hero --hero jedi` deploys as a hero and uses both abilities beside an enemy. Separatist heroes need
  `--faction Separatisten` from the waiting lobby, so `restart` and `join` first.
- `relic` takes the relic and uses the champion's abilities.
- `underfire` stands still in the enemy's sight without shooting back. It reports frames right after a bolt whizzes past
  or a headshot lands, how many of each it heard, and how far each hit moved the player.
- `glint` faces an enemy scout from 20 to 40 blocks and photographs its scope's glint once the scout has the player in
  its sights. A player's own scope needs a second player, which this rig does not have.
- `camera --command sfintro` starts a cinematic and records the camera's pose at every client tick to `trace.json`. The
  report says how long the client really looked through the camera and how evenly it moved within each shot.
- `storyjump` (with `VERIFY_GAME=story`) jumps the party to every stage of the mission with `/story jump` and reports
  `/story state json` at each and the story log at the end.
- `storychapters` (with `VERIFY_GAME=story`) ends the example's first chapter and photographs the way into the
  second, which plays in a world of its own: the ending, the loading screen and the arrival. It reports the chapter,
  world and facts the second one starts with.
- `camera --command "story scene arrival"` traces a story cutscene. Start a mission first, so the camera need not leave
  the waiting lobby's world.

`sternenfront-overrides.yml` makes heroes free and brings the relic early on this network only.
`VERIFY_OVERRIDES=ui-shots-overrides.yml` instead stretches the deploy screen's waits and the kill cam, so each of their
states can be photographed, and lets one bot kill pay for a hero.

The game server joins as group `lobby` to take the first join, and the proxy offers that group the base pack alone. For
Sternenfront and the story, the rig mounts `proxy-starwars-overrides.yml` as the proxy's config, which adds the Star Wars
pack for `lobby`. The proxy's warning that `resource-pack.groups.lobby` is an unknown key is expected, and it offers the
pack anyway. `c packs` shows two `server/` entries when both arrived. A fresh Paper volume starts with
`white-list=true`, which the rig's servers turn off with `WHITE_LIST`.

### Zombies

With `VERIFY_GAME=zombies`. `zombies-overrides.yml` plays three waves that end on a boss one pistol can put down. A
scenario that needs other settings restarts the server with its own on top, written to `build/verify/zombies-config.yml`.
The client draws too slowly to walk, so these scenarios move the player with `tp`.

- `survive` plays a round with what a new player has. It knocks at a door it cannot pay for, then shoots what comes
  through the windows until the round is won or lost, falling back to a yard corner when the horde reaches it.
- `stations` starts with gold for everything and ten minutes before the first wave. It opens every door, clicks every
  offer of every station once, visits a second time where the first was refused for want of power, and takes the gun
  the mystery box rolls. The report has each menu's offers and what each click said and cost.
- `horde --kind frost` plays a round of one wave of a single kind of enemy, `--kind hellhound` and `--kind inferno`
  the hound and the boss wave, and `horde --event blood_moon` forces one wave event. Every hit lands, on a player with
  five times the health who is healed after it, so the wave plays to its end, which wins the round.

## Maps

`dev/verify/verify.py map` runs `dev/mapgen/sturmwerft.py`. It writes the map's blocks as Minecraft functions and its
`arena.yml`, builds them from an endless flat sea on a bare server and saves the result to `worlds/sturmwerft`. The
generator stops if the arena would place a fighter inside a block.

To play a map on this network, start it with `VERIFY_MAP=sturmwerft`, then use the scenarios, `tour` above all.
Scenarios and `restart` follow the map the server is running, and each report names it. `VERIFY_MAP=sternenfront,sturmwerft`
starts both, as the network does. The first is the main world, and the round plays the map its lobby chose, which the
scenarios read from the world the client stands in.

`verify.py map silo7` builds the Zombies map Silo 7 the same way into `worlds/silo7`, and
`VERIFY_GAME=zombies VERIFY_MAP=silo7` plays it. The mapbuilder alone needs up to 3 GB and no client.

## Replays

`dev/verify/verify.py scenario replay` restarts the server with a 75-second round, plays it, starts the replay server,
watches the recording there and reports how many animated bodies it drew.

## Paper combat checks

CI runs `python3 dev/verify/combat.py` after `./gradlew stagePlugins`. It starts the staged Paper build on a temporary
loopback server without Docker and drives a Rush match with Paper test players. It reads the movement packets for a
punch and every stick skin, checks the countdown and damage immunity, fires both bow styles while moving sideways, and
checks cast, reel and rod-to-sword hits. A connected client, the proxy and anticheat still need gameplay checks.

## Single commands

`dev/verify/verify.py c <command> key=value ...` sends one command. They live in `client-mod/.../Commands.java`.

| Command | Fields | Does |
|---|---|---|
| `status` | | window, GUI scale, position, health, hotbar, FPS, dimension, the world border the client holds, the block it looks at and whether it is breaking one |
| `packs` | | the resource-pack IDs currently selected by the client |
| `hud` | | action bar, title, subtitle, boss bars, sidebar and chat as text, each with its width |
| `screen` | | the open screen's title, buttons and container slots |
| `press`, `click`, `close` | `label`; `slot`, `button` | use a dialog button or a menu slot |
| `mouse` | `x y` | moves the cursor in window pixels, for a menu screenshot without a tooltip |
| `hold`, `release`, `tap` | `key`, `ticks`; `times`, `every` | `forward back left right jump sneak sprint attack use swap drop inventory`; `hold` clicks as the key goes down, as a mouse does; `tap` repeats `times` taps `every` ticks apart |
| `hotbar` | `slot` | selects a slot |
| `look`, `look_at`, `aim` | `yaw pitch`; `x y z`; `name` | turns the camera, `aim` to the nearest match |
| `command`, `chat` | `text` | sends either as the player |
| `gui_scale`, `window` | `value`; `width height` | changes the UI scale or the window |
| `option` | `fov fov_effects render_distance particles perspective hide_hud` | client options; `fov_effects` is the 0 to 1 FOV effects slider |
| `screenshot`, `capture` | `name`; `frames every` | one image, or one every few ticks |
| `trace` | `ticks` | the camera entity's position, rotation and type at the end of each client tick |
| `entities` | `radius totals_only` | what the client sees around the player |
| `events` | `since` | every change to the HUD, screen, camera entity, health, chat, field of view and use key and every sound played, by client tick, recorded each tick so nothing short-lived is missed |

`verify.py rcon "<command>"` runs a server command, such as `damage`. The console stands in the main world and a round
plays in a world of its own, so a bare `tp Verify x y z` takes the player out of the round. Use
`execute at Verify run tp Verify x y z` instead.

## Limits

The software renderer runs at a few frames per second, so a capture samples an animation rather than showing every
frame. The default 960x540 at GUI scale 2 has the same layout as 1080p at scale 4 and draws faster. Audio has no output
device, so `events` says which sounds played, not how they sound. A round's state varies, so compare what reports say
rather than pixels between runs. The renderer's memory grows until the container's ceiling stops the client, after
roughly 15 to 25 minutes. Docker restarts it and `join` reconnects.

LuckPerms downloads its libraries on the proxy's first start. A proxy stopped during that start can keep a truncated
jar in `/server/plugins/luckperms/libs` and then fails to load LuckPerms at every start. `up` waits for that first start
and never restarts the proxy. If `restart velocity` or `down` interrupted one anyway, delete that folder and restart the
proxy, or `down -v` and start over.
