# BlockcraftReplay

BlockcraftReplay records rounds from the shared `Round` lifecycle and plays them in disposable worlds on a dedicated
`replay` server. [config.yml](src/main/resources/config.yml) holds every limit named below.

`/replay` opens the most recent recordings. Players can view rounds they took part in, and `blockcraft.replay.staff`
(operators by default) can view all of them. `blockcraft.replay.use` defaults to everyone. A right click on a recording
in the menu keeps it as the player's favourite: favourites come first and are never deleted. `/replay play <id>` opens
a recording on the replay server. The viewer's hotbar and `/replay pause`, `speed`, `seek` and `stop` control playback.
Viewers cannot interact with the recording.

In a client, play a round on a game server, then open it with `/replay` and check seeking, speed, the participant
picker and leaving.

## Deployment layout

Compose adds BlockcraftReplay to every Paper server except Knockback FFA, plus a separate `replay` service. All of them
mount the shared `replays` volume at `/replays`, which the `replay-storage` initializer gives to user and group `1000`.
`BLOCKCRAFT_REPLAY_DIRECTORY` overrides the storage directory.

Playback must run without game plugins, because game listeners are not isolated by world. The `replay` service
therefore carries only LuckPerms, BlockcraftAPI, BlockcraftCore, BlockcraftReplay, BetterModel, ViaVersion and GrimAC.
Viewers wait on the shared waiting island (`BLOCKCRAFT_WAITING_TEMPLATE`) while a recording loads.

The database holds the history, participant access and viewing requests, and the recording files stay on the shared
volume. The replay server must keep running for retention and orphan recovery.

## What a recording misses

Terrain outside the captured chunks is missing. A captured chunk leaves out the air above its highest and below its
lowest section that holds a block, so a sky map costs a few sections per chunk instead of the world's full height. A
chunk captured later in the round shows its state at capture from the start of playback.

A recording does not hold experience orbs, falling blocks, fishing hooks, riding passengers, chat, sounds, particles,
camera input, private inventories, or block-entity contents. A mob's appearance does not follow equipment changes after
it was first seen. Block changes by other plugins appear only if the plugin fires `BlocksChangedEvent`, and hitscan
shots only if the game fires `ShotEvent`. Eliminated players disappear from the actor roster.

Vanished players and their projectiles are left out. A label the game shows in each player's language plays in German. A
label created with its own audience is left out, even when that audience is everyone, and so is one that follows a mob
or an entity hidden by default. A label that follows an entity hidden from a player in its world is left out for as long
as that entity stays hidden. Equipment keeps its look, but custom data, container contents, book text, names and lore
are dropped.

## When a recording hits a limit

A round whose play area covers more chunks than `max-chunks` is not recorded, and the game server's log names the map,
its chunk count and the limit. The play area's chunks are reserved, so the chunks around players never crowd it out.
Once the rest of the limit is spent, chunks outside the play area are left out. A round without a play area ends at the
limit instead. Entities may use half of a recording's object budget; after that the recording keeps only players and
terrain. An entity snapshot over 16 KiB keeps only the entity type. A recording that reaches a duration,
event, terrain, object or size limit ends there and is marked partial. An overloaded writer queue aborts the recording
instead of blocking the game thread.

Recordings enter the history after the round ends. Storage admission reserves space for a recording's maximum size and
counts incomplete files, but not favourites, which a `<id>.keep` marker beside the archive names. Servers can race
during admission, so the shared storage limit is not a strict quota. Retention removes old completed files and
incomplete files older than the retention time plus one hour, and keeps the `.keep` markers in line with
`bc_replay_favourites`.

## Playback

- Playback worlds use Easy difficulty, because Minecraft refuses to create monsters in Peaceful.
- Recorded entities return as copies with no AI, gravity, owner or fuse. Projectiles and TNT also get their recorded
  velocity, because clients predict their flight.
- A seek skips swings, hurt flashes, deaths and explosion effects, and writes only the blocks that differ.
- A viewer who leaves goes back to the group they opened the recording from if it has room, otherwise to the lobby. If
  they are still on the replay server after five seconds, playback ends there and restores their inventory, location
  and movement settings.

## Archive compatibility

Recordings use a versioned, compressed binary format. Publication markers let the replay server recover history entries
after a database failure. Playback requires the recording's Minecraft version to match the server exactly. Format
version 5 leaves out a chunk's air, so a server that reads only up to version 4 refuses it instead of dropping block
changes outside the stored height. Versions 2 to 4 still play, without what they lack. Version 1 does not.
