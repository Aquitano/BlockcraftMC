# Zombies

Zombies is wave survival for one to four players on two maps, Außenposten and Silo 7. Players earn gold in the match,
buy doors, power, perks and guns, and hold out until the final wave. Bleeding out removes perks, keeps weapons, and
returns the player at the next intermission. In solo play, Quick Revive is consumed to survive one lethal hit. Losing
the last fighter or exceeding a wave's time limit ends the match.

`/zombies` opens the player guide. Right-click fires, left-click reloads, and the third slot holds the knife. Sneak near
a broken window to repair it or near a downed teammate to revive them. `/play zombies` joins, staff shorten the lobby
countdown with `/start`, and a player who joins after the match starts watches it.

## The run

A run lasts 20 waves. The lobby votes Normal, Schwer or Albtraum with the hotbar's difficulty item, and a lobby that
does not vote plays Normal. Every run also draws one situation, such as an unstable power grid or an armored horde.
Both come from `difficulties` and `situations` in `config.yml`, where an operator's file can add situations, each with
its `situation.<key>` texts in `messages.yml`. A wave spawns in surges with short breathers (`pacing`). After every
fifth wave each player picks one of three boons that last the run (`boons`); whoever has not picked when the next wave
starts gets one by chance. The grenade power-up puts grenades in the fourth slot, thrown with a right click.

Three kinds wear creature models through BetterModel. The Lauerer leaps on a fighter with no teammate close and holds
them until a teammate hits it. The Rammbock charges in a straight line; a fighter who steps aside sends it into a wall,
where it stands stunned and takes double damage. Kabelratten run for the generator while the power is on and cut it.
From wave 4 something lives under the floor and bites whoever stays near one spot, unless they sneak at a window, a
revive or the generator. Hellhound waves send plain black wolves. Each new kind explains itself in chat the first time.

## Bosses

Every tenth wave brings the Inferno. Each attack draws its zone on the floor in dust while a sound rises, and the zone
fills as the attack lands, so a fighter who reads it steps out. It stops turning just before it strikes. After each
attack its back stays open, and hits from behind deal more. Below half health it attacks faster and leaves burning
ground. Instant kills spare it.

Every boss has a stance. Each hit wears it down, a knife stab or a grenade's burst most, and it recovers after six
seconds untouched. Worn out, the boss collapses after its attack, and the first knife stab into its back is a riposte
that takes a share of its health. A grenade never hurts a boss, only its stance. A light pulses from its back while its
core is open.

Hits mark the crosshair with a sound: white corners for a hit, orange with a diamond for a headshot, thick red for a
kill. On a boss, a teal diamond marks a hit on the open core, violet split corners the blow that breaks its stance, and
gold corners a riposte. Without the pack a player hears only the sounds.

## Kammer 7

Silo 7 hides a quest. When the power first runs, a recording of Dr. Winter asks for three parts for the freight lift in
the workshop. They float above three note lecterns outside the yard and the silo, and a fighter who walks up to one
takes it for the team. With all three, the lever post beside the lift glows through walls. Sneaking there while the
power runs repairs the lift, and a click or sneak calls it. The lift waits until every standing fighter is on its
platform, then leaves after a five-second countdown that anyone stepping off stops. A downed fighter on the platform
rides along.

Halfway down, Exemplar 7 breaks out of its chamber and charges across the silo, and both gallery stairs come down. Once
the riders leave the lift tunnel, or eight seconds after arrival, it caves in, so the silo floor is a closed arena. The
run waits from the departure until the fight ends: nothing spawns and no clock runs down. Fighters who are down or out
come back at each of Exemplar 7's phase roars. The silo gate opens for free only when the boss cannot be called, which
ends the quest.

Exemplar 7 fights in strings of attacks. At 70 % and 35 % it roars, untouchable for three seconds, and heals every
fighter by a quarter; each phase adds moves, among them a ring across the whole silo floor that only a jump clears. No
hit takes more than 55 % of a fighter's health. Its health depends on the team's size, not the wave, and the harder
difficulties make it hit harder and wind up sooner rather than last longer. A fighter who stays out of its reach draws
falling debris. Killing it wins the run, and the first kill unlocks `zombies.secret.exemplar7` with `quest.coins`
network coins.

Dr. Winter's four recordings are `quest.radio` in `messages.yml`, shown in chat as subtitles.
`resourcepack/ZombiesRadio.py` renders them and records new takes with an ElevenLabs key when a line changes.

## The resource pack

With the pack, the held gun appears in the bottom-right corner on the action bar, with its clip, reserve and reload
progress. A short notice hides the panel until it ends. Without the pack the action bar names the gun, its ammunition
and the gold.

Each station with up to four offers opens a screen of cards with picture, name, effect, price and state. A card's
words are in `messages.yml` under `shop.card`, `shop.state` and `perk.card`, short enough for two lines of sixteen
capitals. Without the pack, or with more than four offers, the station opens a chest.

## Choose the map

Each map is a world template with its arena in `blockcraft/Zombies/arena.yml`: Außenposten in
[`worlds/zombies`](../../worlds/zombies), Silo 7 in [`worlds/silo7`](../../worlds/silo7). Compose names both in
`BLOCKCRAFT_WORLD_TEMPLATE`, and naming one plays only that map:

```yaml
BLOCKCRAFT_WORLD_TEMPLATE: /worlds/zombies,/worlds/silo7
```

Every round plays a fresh copy of a template, and the server restarts after `rounds-in-place` rounds. Staff pick the
map with `/forcemap <map>`, where the map is the template's folder name (`zombies`, `silo7`). Without a template the
round plays the main world, and the server restarts after every round. [`dev/mapgen/silo7.py`](../../dev/mapgen/silo7.py)
generates Silo 7, and [SILO7.md](../../dev/mapgen/SILO7.md) describes its layout.

`/setup` and `/map save` work on the main world, the first map in the list. To edit Silo 7, name it first or alone, as
`dev/verify` does with `VERIFY_GAME=zombies VERIFY_MAP=silo7`.

## Configure the map

For a world without an arena definition, the plugin copies the bundled [arena definition](src/main/resources/arena.yml).
Its generator (`StarterArena`) builds into an empty 127 by 127 region above Y=95 from a fixed seed and refuses to
replace existing blocks. Change `origin` if that region is occupied, or set `starter.build: false` for a hand-built
arena.

Edit `rooms`, `windows`, `stations`, and `notes` in the map's `arena.yml`:

- Window, station and note locations must lie in their named room.
- The `yard` room starts unlocked and needs at least one window, so the first wave can spawn. Each other room has a
  gold price and a door box, or is reached through `doors`.
- An entry in `doors` names two `rooms`, a `price` and a door `box`. Buying it unlocks whichever room was still closed,
  so several doors can lead into one room. Enemies path door by door, so each side of a door needs open floor within
  four blocks, up to three blocks lower for stairs.
- Door and window block data define the blocks the plugin resets at startup and shutdown.
- Each window opens from an enclosed spawn room that players cannot enter. A window without boards blocks players like
  a wall while enemies still climb through.
- A `PERKS` station with a `perk` sells that one; without one it sells them all.
- Every waxed copper bulb inside a room is a power light.
- Each note is a lectern with its text in `messages.yml` under `note.<id>`. The first read unlocks `zombies.note.<id>`
  and pays `rewards.note` network coins.
- A `quest` section places the Kammer 7 quest, as [SILO7.md](../../dev/mapgen/SILO7.md#quest-spots) lists for Silo 7.
  Its `stairs.gate` must name a door, which opens only when the quest has to end without its boss. A `quest.parts`
  list of points replaces the lecterns as the parts' spots.

Use `/setup lobby`, `/setup spawn`, and `/setup spectator` at each position, `/setup check` to check the layout, then
`/map save`. A save writes the intact doors, barricades and what Kammer 7 breaks, even during a match.

## Tune the match

The bundled [config.yml](src/main/resources/config.yml) holds the waves, events, weapons, enemies, perks, prices, gold
and the quest's timings under `quest`. `rewards` pays network coins through the round summary.

A boss is an enemy kind with an entry under `bosses`; the comment above it lists every key. Its texts are
`boss.<kind>.phase-<n>` in `messages.yml`. The code lives in `game/boss`, and `Bosses` connects it to the waves. A boss
reports hits on its core, stance breaks and ripostes through `BossHost.impact`, which draws them with the API's
`HitMarkers`. Kammer 7 opens the fight with `BossFight.script`, which plays Exemplar 7's `breach` charge towards the
arena's `quest.boss.charge`.

## Debugging

`/zdebug` forces a run's state, so a feature can be tested without playing up to it. It needs
`blockcraft.zombies.debug`, which operators hold and the `dev` group and above get through `blockcraft.*`. Every use goes
to the console as `[zdebug] <name>: <command>`, and the round line of a round in which one changed anything ends in
`, debug`, so balance work can leave it out. Subcommands that work on a position or on the caller's own fighter need a
player; the rest also run from the console.

| Subcommand | What it does |
| --- | --- |
| `info`, or none | Wave, phase, difficulty, situation, enemies, power, event, quest step and each boss's phase, health, move and stance. In the lobby, what the next round is forced to. |
| `wave <n>` | Ends the running wave without its rewards and starts wave `n` at once. |
| `wave skip` | Removes the wave's enemies, so it clears as usual with its rewards and boon pick. |
| `boss <inferno\|exemplar7>` | Spawns that boss five blocks ahead. In an intermission the next wave starts first. |
| `boss phase <n>` | Drops the nearest boss's health just below phase `n`. |
| `boss kill` | Kills the nearest boss as a hit would, so Kammer 7 counts it as won. |
| `boss move <move>` | The nearest boss plays that move next, whatever its range and phase. |
| `boss string <move>` | The nearest boss plays that move next with every link that follows it in its current phase. |
| `boss stance <0-100>` | Sets the nearest boss's stance to that percent; at 0 it collapses after its attack. |
| `boss trace` | Toggles chat lines on every choice a boss makes: the move and why, its target and its stance. |
| `boss reload` | Reads `bosses` from config.yml again for every later fight until a restart. A broken file is refused with its error, and a running fight keeps its moveset. |
| `quest <hook\|parts\|repair\|board\|ride\|breakout>` | On Silo 7, plays Kammer 7 up to that step as if the team had done the ones before it. Before the first wave, `board` and later start one. |
| `quest status` | The platform's count while the lift boards, when the ride arrives, and whether the stairs and the tunnel came down. |
| `power` | Turns the power on as the generator does. |
| `doors` | Opens every door and unlocks every room. |
| `gold <amount>` | Adds gold to the caller. |
| `god` | Toggles whether the caller takes damage, until they leave or the round ends. |
| `heal` | Full health for the caller, standing them up first if they are down or out. |
| `powerup <max_ammo\|double_gold\|instant_kill\|grenades>` | Drops that power-up at the caller's feet. |
| `grenades <n>` | Gives the caller `n` grenades, up to `grenades.max`. |
| `boon <boon>` | Grants the caller that boon. |
| `boons` | Opens a boon pick for the caller now. |
| `event <blood_moon\|power_outage\|bounty\|toxic_fog>` | Starts that event in the running wave, if its conditions hold. |
| `situation <key>`, `difficulty <normal\|hard\|nightmare>` | In the lobby only: what the next round plays, over the draw and the vote. |
| `spawn <kind> [count]` | Sends enemies of that kind in through random open windows, a boss ahead of the caller. |

## Validate changes

`./gradlew :paper:zombies:test` runs the unit tests. The creature models need BetterModel, which the `zombies` service
loads; under `runServer` they stay plain mobs. The [playtest checklist](TESTING.md) covers the client checks.

The [map inspector](../../dev/map-inspector/README.md) shows a saved arena in 3D. It reads `worlds/zombies`, so run
`/map save` first:

```sh
uv run dev/map-inspector/map_inspector.py --maps zombies
```
