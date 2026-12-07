# TTT

`paper/ttt` plays TTT (Trouble in Terrorist Town) in the `ttt` group, and TTT 2, the same game with chores and
sabotage, in the `ttt2` group: up to `players.max` players on one map, a few of them traitors. Every key named below is
in [config.yml](src/main/resources/config.yml).

## A round

1. The lobby waits on the [shared waiting island](../../worlds/README.md#shared-waiting-island) until `players.min` are
   there; a round never starts with fewer than `players.round-minimum`. Everyone votes for the map with the hotbar's
   vote item, and staff decide with `/forcemap <map>`.
2. Preparation: everyone starts at the map's spawns and loots. Nobody can be hurt, and nobody knows a role yet.
3. The roles are drawn: traitors, from `roles.detective-min-players` on detectives, the rest innocents. If fewer than
   `players.round-minimum` are left by then, the round ends without a winner. Traitors learn each other, and everyone
   learns who the detectives are. How many traitors there are is never announced.
4. The innocents and detectives win when no traitor is left or the time runs out; the traitors win when nobody else is
   left. The whole side wins, dead members included.
5. The lobby then opens again on the same server, and every round starts on a fresh copy of its map. After
   `rounds-before-restart` rounds, or `idle-restart-minutes` without players, the server restarts.

The round keeps its kills secret (`RoundSummary.keepKillsSecret`), so no streak, kill effect or killer's name shows.
The dead lie where they fell as "Unbekannte Leiche". Right-clicking a corpse privately reveals its name and role to the
finder, and each player's sidebar counts the victim among the living until that player inspects the body. While the
round runs, a living player's tab list names only themselves, so no death, mask or quit shows in it. The DNA
scanner reports whether foreign DNA is present and the time since death, never the killer. Dead players watch, and
their chat reaches only other spectators.

A traitor's chat message that starts with `#` reaches only the living traitors; `/tc <Nachricht>` writes one.

## The maps

On every map, a right-click on a chest removes it and gives one item from `chests.loot`, picked by weight. Every ender
chest holds the round's one iron sword, given once and only after the preparation. Nothing can be broken or taken, and
nothing placed but the shop's landmines, fake chests and heal stations.

The **traitor tester** works the same on every map. Pressing its button from inside closes the doorway with glass. After
a delay the lamps turn red if a traitor stands inside, lime otherwise, and everyone is told who pressed it.

The imported maps also have a **traitor trap**: a pit with lava under the tester's floor and a hidden button that only a
living traitor can press, once per round. Deaths in the pit count as the presser's kills unless combat credits another
player.

**Traitor doors** are iron doors into passages that open for a living traitor's right-click and stay shut for everyone
else.

**Schattenbach** is an abbey village `TownBuilder` builds into an empty world at every start (vote key `schattenbach`)
and keeps in `ttt-built-maps/` as the template for later rounds. Its tester stands in the town hall, with the trap's
button behind the kegs in the Ratskeller. Two traitor passages run from the mausoleum to the crypt and from the inn's
cellar to the mill's gear room.

**Novigrad** is the harbour cut from the [Zeitkapsel exhibit](../../worlds/README.md), and the map TTT 2 is built for.
Its tester stands in the customs house east of the quay, and the blackout is mended in the vaulted cellar north of the
harbour. `dev/mapgen/novigrad.py` writes its fittings and `map.yml`, and its `--apply` builds them into a fresh import.

**Vineyard**, **Minecraft** and **Raid** are imported maps from ClayMC (see [the import](../../worlds/README.md#ttt)).
They live in the TTT map bundle, `worlds/ttt/blockcraft/TTT/maps/<key>/`, each as a `map.yml` and its dimension folder
`world/`. At startup the server adds every valid map to the vote; one whose `map.yml` lacks something is skipped and
named in the log. If the chosen world fails to load, the round uses Schattenbach and announces it.

To add a map, import it with `./gradlew importMap -Psource=<old world> -Playout=dimension -Pmode=void
-Ptarget=worlds/ttt/blockcraft/TTT/maps/<key>/world` and write its `map.yml`, using
[Vineyard's](../../worlds/ttt/blockcraft/TTT/maps/vineyard/map.yml) as the model. Chests and ender chests need no entry.

- `border` is the world border, a square round x/z. `icon` is what the vote shows.
- `spawns` holds one spot per player; more players than spawns share them.
- `tester.zone` is the box whose occupants are tested, and `tester.entrance` is shut with glass during a test.
  `tester.lamps` can be any blocks; they turn red or lime while the result shows.
- `tester.trap` is optional: its `button`, and the `floor` that opens over the pit.
- `traitor-doors` is optional: the lower half of each iron door that opens only for living traitors.
- `tasks` is optional and makes the map playable in TTT 2: the `generator` where a blackout is mended, and `chores`,
  each with a `key` for its texts under `tasks.chores.<key>` in messages.yml, `visible: true` for a chore others see
  done, and one of `hold: <spot>`, `puzzle: <spot>` with an optional `game` (one of `task/game`, the key by default),
  or `fetch: <spot>` with `to: <spot>` and a `cargo` item. A sabotage reaches every wooden door and light inside the
  border, so these need no entry.

The server's template is `worlds/ttt`. Its overworld is the lobby only when `BLOCKCRAFT_WAITING_TEMPLATE` is unset.

## Shops and points

Traitors and detectives get a shop item in the last hotbar slot and earn points for kills across sides. `ShopItem` says
who can buy what, `shop.items` in `messages.yml` says what each item does, and the comment on `shop` in `config.yml`
gives its numbers.

The lighter and the mask work on a corpse without identifying it, and the other items identify it privately first. A
mask, vest, stun, radar or jammer ends when its holder dies or leaves. Explosions break no blocks and count as the
owner's kill, even once the owner is dead; so do the bear trap's and a poisoned heal station's hurt.

## TTT 2

A server whose `BLOCKCRAFT_TTT_MODE` is `tasks` plays TTT 2, as the compose service `ttt2` does in its own group. Both
modes share the stats, karma and the lobby. TTT 2 plays Schattenbach and every imported map whose `map.yml` has
`tasks`. The settings are under `tasks` in config.yml.

- No name shows above a head. Detectives wear a blue cap instead of a blue name.
- The sun goes down over the round, from noon at the role draw to midnight at the time limit (`tasks.dusk`).
- Innocents and detectives share a pool of chores, and each gets a suggested route through it. The navigation book in
  hotbar slot eight selects a task and shows its direction. Traitors can find stations but cannot complete tasks.
- Chores are held at a station, played as a game (`task/game`), or carried across the map. A hit or walking off breaks
  a held chore. Each completion earns credit and one pick from `tasks.loot`, and finishing the pool wins the round.
- Traitors sabotage from a row in their shop, one at a time: a blackout until someone mends the generator, locked
  doors, and a broken tester until it is mended at its button.

## Karma, health, rewards

Karma lives in `bc_ttt_karma` and stats in `bc_ttt_stats`. Every blow scales with the attacker's karma, which the lobby
sidebar shows. There is no hunger, and without `natural-regeneration` only medipacks, heal stations and a traitor's kills
heal. Combat is 1.8-style (`pvp.legacy-combat`). A team kill pays nothing.

## Testing

A round needs a client test with at least three accounts (`/start` shortens the lobby, `/forcemap` picks the map): the
vote, roles, chests, the tester on every map with and without a traitor and with a spoofer, the trap, a traitor door, a
corpse identified and scanned, every shop item, a team kill's karma, both endings, and a second round on the same
server. TTT 2 needs the same on the `ttt2` server, plus each chore kind and game, the win by chores and each sabotage
with its repair.
