# Zombies

Zombies is wave survival for one to four players on two original maps, Außenposten and Silo 7. Players earn gold in
the match, buy doors, power, perks and guns, and hold out until the final wave. Bleeding out removes perks, retains
weapons, and returns the player at the next intermission. In solo play, Quick Revive is consumed to survive one lethal
hit. Losing the last fighter or exceeding a wave's time limit ends the match.

Three kinds wear creature models through BetterModel, and each asks the team for something else; hellhound waves
send plain black wolves. The Lauerer leaps on a fighter with no teammate close, and holds them so they cannot shoot until a teammate hits
it. The Rammbock paws the ground and charges in a straight line: a fighter who steps aside sends it into a wall, where
it stands stunned and takes double damage; outside a window its charge smashes every board at once. Kabelratten run for
the generator while the power is on and cut it as the outage event does. From wave 4 something lives under the floor:
whoever stays near one spot hears it rumble and is bitten if they stay. Sneaking at a window, a revive or the generator
does not count. Each new kind explains itself in chat the first time it appears.

Every tenth wave brings the Inferno, a boss that fights like one in a souls-like game. Each attack draws its zone on the
floor in dust while a sound rises, and the zone fills just as the attack lands, so a fighter who reads it steps out:
a leap onto where they will be, a sweep of flame, a charge down a lane that stuns it against a wall, a stomp whose ring
of fire they jump, and a fireball they can shoot down. It turns after its target only so fast and stops turning just
before it strikes, so a late sidestep still dodges. Between attacks it circles its target. After each attack its back
stays open for a moment, and hits from behind deal more. Below half health it roars, attacks faster, sometimes chains a
second attack and leaves burning ground. A bar shows its health, and instant kills spare it.

Every boss has a stance that the players need to know about. Each hit wears it down: a bullet a little, a flame less, a
knife stab or a grenade's burst a lot, a hit on its back more. Near the end of a wind-up and while it attacks only a
quarter counts, and left alone for six seconds the stance comes back. Worn out, the boss collapses as soon as its attack
is over, its back wide open, and the first knife stab into its back then is a riposte that takes a share of its health.
It rises with part of its stance and cannot collapse again for a while. A grenade never hurts a boss, only its stance.
While a boss's core lies open, after an attack, stunned or collapsed, a light pulses up from its back, and a chime rings
as it opens and a lower one as it closes.

Every hit marks the shooter's crosshair with a sound of its own: white corners for a hit, orange ones with a diamond
above for a headshot and thick red ones for a kill. On a boss a hit on its open core draws a teal diamond round the
crosshair with a crystal crack, the blow that wears its stance out violet split corners with a shield breaking, and a
riposte gold corners round the diamond with a bell. A stronger mark stays until it lapses, the pellets or flames of one
shot ring once, and burning marks nothing. Without the pack a player hears the sounds alone.

Dr. Winter speaks four radio recordings during Kammer 7: when the power first runs, when the parts are found, when the
lift's countdown starts and at the breakout. Their words are `quest.radio` in `messages.yml`, shown in chat as subtitles, and
`resourcepack/ZombiesRadio.py` renders the recordings, recording new takes with an ElevenLabs key when a line changes.

Silo 7 hides a quest, Kammer 7. When the power first runs, a recording of Dr. Winter asks for three parts for the
freight lift in the workshop: a Seilwinde, a Steuerplatine and a Getriebe. They float, glowing, above three note
lecterns outside the yard and the silo, each in another room, and a fighter who walks up to one takes it for the team.
With all three, the lever beside the lift and its post glow through walls under a slow column of sparks. Sneaking there
while the power runs repairs the lift, and a click or sneak there calls it. The lift waits until every fighter on their
feet stands on its platform, counted in the sidebar and on the action bar, then leaves after a five-second countdown
that anyone stepping off stops. The downed hold nobody up, and one lying on the platform rides along. Its grate turns
into an invisible floor and a copy of the platform and its hoist jolts and creaks at the top for two seconds, then
glides down the shaft in three and lands with a crash, each rider on a seat that lets nobody off. The seats move in one
teleport the client draws over the whole glide, since Grim flags a rider whose vehicle teleports in steps. Halfway down
Exemplar 7 breaks through its wall and charges across the silo into the east
gallery stairs, and both stairs come down in dust. Once it is out on the floor its chamber caves in, and rubble fills
the opening flush with the silo wall; whoever stood inside is put in front of it, and the brood comes out there. The
riders step off at the lift's foot, and once they are out of
the tunnel, or eight seconds after the arrival, it caves in behind them, so the floor is a closed arena. From the
departure until the fight ends the run waits: the wave's enemies leave the arena, nothing spawns, and neither the
wave's nor the intermission's clock runs down. No wave ends during the fight, so whoever is down or out comes back at
each of Exemplar 7's phase roars, in front of the tunnel. The silo gate opens for free only when the boss cannot be
called, which ends the quest. It is the harder boss and fights in strings: a knuckle slam, a low backhand to jump, a double slam that turns into a
lunge when its target dodges with a sprint-jump or a dart sideways, a lunge that seizes one fighter it can see until the others shoot them free, a charge
that never runs at a target behind cover, an overhead
smash held for a random time, a feint that starts like the knuckle and becomes the backhand, a roaring
stomp and a lobbed acid orb to shoot down. At 70 % and 35 % it roars untouchable for three seconds, throws everyone back
and gives every fighter a quarter of their health. From 70 % it adds a triple string, a double charge, debris on every
fighter far away, a flare that spares only those close to it, a leaping slam, the brood and its signature stomp: it
roars, cracks run across the floor while a charge rises, and a ring sweeps 30 blocks out over the whole silo floor
that only a jump from one's own floor clears, struck two ticks behind where it is drawn so a late jump still counts.
From 35 % it winds up faster, adds a link to every string, follows its flare with the stomp, sends a second ring after
each stomp and hurls whoever it seizes, unless they fight alone. No hit takes more than 55 % of a fighter's health, whatever the difficulty. Its health
depends on the team's size, not the wave, and grows less than the team does; Schwer and Albtraum make it hit harder,
wind up sooner and pause less rather than last longer. Its open core takes four times the damage just after an attack
and three times while it is stunned against a wall or collapsed, and a riposte takes a tenth of its health, so a team
that plays the core kills it in about half the time of one that does not. It is too big for the silo's tunnels, so its orbs and leaps reach a fighter
there, and one who stays out of its reach for 12 s brings down three pieces of debris around them, again every 12 s,
and from 20 s the flare. It only goes after fighters in
the silo, never through the rock to the surface. Killing it wins the run, and the first kill
unlocks `zombies.secret.exemplar7` with `quest.coins` network coins. The sidebar follows the quest under KAMMER 7.
The quest comes from the arena's `quest` section, which Außenposten lacks; a `quest.parts` list of points there
replaces the lecterns as the parts' spots.

A run lasts 20 waves. The lobby votes Normal, Schwer or Albtraum with the hotbar's difficulty item, and a lobby
that does not vote plays Normal. Every run also draws one situation, such as an unstable power grid or an armored
horde, and names both at the start and in the sidebar. Each comes from `difficulties` and `situations` in
`config.yml`, where an operator's file can add situations of its own, each with its `situation.<key>` texts in
`messages.yml`. A wave spawns in surges with short breathers
between them (`pacing`). After every fifth wave each player picks one of three boons that last the run, such as more
damage or rounds back per kill (`boons`); whoever has not picked when the next wave starts gets one by chance. The
grenade power-up puts grenades in the fourth slot, thrown with a right click (`grenades`).

`/zombies` opens the player guide. Right-click fires, left-click reloads, and the third slot holds the knife. Sneak near
a broken window to repair it or near a downed teammate to revive them.

With the resource pack, the held gun appears in the screen's bottom-right corner: its side view, the clip over the
reserve, and a bar of the clip that turns red at a quarter and fills gold while a reload runs. An upgraded gun has a gold
frame. The panel rides on the action bar, so reviving a teammate and repairing the generator keep their text in the
line's middle beside it, and a downed player sees only the bleed-out countdown. A short notice, such as a purchase,
hides the panel until the notice ends. Without the pack the action bar names the gun, its ammunition and the gold as
before; with it the gold stays in the sidebar.

With the pack, each station opens a screen of its own instead of a chest of items: up to four offers as cards with
the offer's picture, its name, a line on what it does and a band with its price and whether it can be bought, is
already owned, wants power or is at its maximum; the header shows the station and the player's gold. The armory's gun
cards show damage and clip, and the swap screen puts the offered gun above the two carried ones, an arrow leading to
each. A card's words are in `messages.yml` under `shop.card`, `shop.state` and `perk.card`, short enough for two lines
of sixteen capitals. Without the pack, or at a station with more than four offers, the chest stays.

## Run it

From the repository root, build the plugins and start the local services:

```powershell
.\gradlew.bat stagePlugins
docker compose up -d mariadb velocity lobby zombies
```

Join through Velocity and run `/play zombies`. One player starts the lobby countdown, and staff can shorten it with
`/start`. A player who joins after the match starts watches that match.

For the host run task, start the local database first, then run:

```powershell
docker compose up -d mariadb velocity
.\gradlew.bat :paper:runServer -Pgame=zombies -Pplugins=core,zombies
```

Both commands announce the `zombies` server group.

## Choose the map

Each map is a world template with its arena in `blockcraft/Zombies/arena.yml`: Außenposten in
[`worlds/zombies`](../../worlds/zombies), Silo 7 in [`worlds/silo7`](../../worlds/silo7). Compose mounts both and
names both in `BLOCKCRAFT_WORLD_TEMPLATE`. Naming one plays only that map:

```yaml
BLOCKCRAFT_WORLD_TEMPLATE: /worlds/zombies,/worlds/silo7
```

Every round plays a fresh copy of a template in a world of its own, which goes with the round while the server copies
the map anew in the background. The next round follows on the same server, `rounds-in-place` times before it restarts.
With two or more maps the lobby votes with the hotbar's vote item or leaves the map to chance. Staff decide with
`/forcemap <map>`, where the map is the template's folder name (`zombies`, `silo7`). The chosen map loads and is
prepared `countdown.vote-closes-at` seconds before the start, when the vote closes. Without a template the round plays
the main world, and the server restarts after every round. Silo 7 is generated by [`dev/mapgen/silo7.py`](../../dev/mapgen/silo7.py),
and [SILO7.md](../../dev/mapgen/SILO7.md) describes its layout, its quest spots and the checks its generator runs.

`/setup` and `/map save` work on the main world, the first map in the list. To edit Silo 7, name it first or alone, as
`dev/verify` does with `VERIFY_GAME=zombies VERIFY_MAP=silo7`.

## Configure the map

The saved [Außenposten template](../../worlds/zombies) includes the arena and its map-owned `blockcraft/Zombies/arena.yml`.
Both local launch options restore that template before starting the game.
For a new world without an arena definition, the plugin copies the bundled [arena definition](src/main/resources/arena.yml).
Its generator (`StarterArena`) uses an empty 127 by 127 region above Y=95 and refuses to replace existing blocks.
A fixed seed makes every generated copy identical.
Change `origin` before generation if that region is occupied. Set `starter.build: false` for a hand-built arena.

Edit `rooms`, `windows`, `stations`, and `notes` in the map-owned file to change the layout:

- Window, station and note locations must lie in their named room.
- The `yard` room starts unlocked. Each other room has a gold price and a door box, or is reached through `doors`.
- An entry in `doors` names two `rooms`, a `price` and a door `box`. Buying it opens that door and unlocks whichever of
  the two rooms was still closed, so several doors can lead into one room and rooms can form loops. Its label names
  both rooms. Enemies reach a fighter in another room door by door, so each side of a door needs open floor within
  four blocks of it, up to three blocks lower for stairs. An enemy stuck far from every fighter climbs back in at a
  window nobody sees; a stuck boss goes back to the middle of its arena, the quest's or its room's.
- Keep at least one window in `yard`, so the first wave can spawn before players buy a door.
- Door and window block data define the blocks the plugin resets at startup and shutdown.
- A `PERKS` station with a `perk` sells that one; without one it sells them all. A station added to the file after the
  map was saved gets its block from the starter at the next start.
- All eight windows have enclosed spawn rooms, with iron bars above the opening. Mobs approach the boards inside those
  rooms, break them, and walk through the opening. Players cannot enter spawn rooms, even when the adjacent wings are
  open. The courtyard windows lead into locked storerooms, and each outer window has a barred gate in the perimeter
  fence. A window without its boards stops players as a wall does: while a round runs, every player in the arena is
  told that the boards' cells, and any open cells above them in the bay, are barrier where the server has air, so the
  horde still climbs through and pathfinding is untouched. The move guard that keeps players out of spawn rooms stays
  behind it. A knife swing at the opening is traced on the server, so a zombie in the window can still be stabbed.
- Every waxed copper bulb inside a room is a power light. The plugin switches them off at startup, and they light up in
  order of distance from the power station when the power is bought.
- Each note is a lectern with its text in `messages.yml` under `note.<id>`. Between waves a click opens it; during a
  wave the click only files it, and `/zombies` shows every filed note under the rules. The first read unlocks
  `zombies.note.<id>` and pays `rewards.note` network coins.
- A `quest` section places the Kammer 7 quest, as [SILO7.md](../../dev/mapgen/SILO7.md#quest-spots) lists for Silo 7.
  Its `stairs.gate` must name a door, which opens only when the quest has to end without its boss.

Use `/setup lobby`, `/setup spawn`, and `/setup spectator` while standing at each desired position.
Run `/setup check` to check the layout and spawn, then `/map save` to publish the map template.
A map save writes the intact doors, barricades and what Kammer 7 breaks (its wall, the lift's grate and hoist, the
tunnel and the gallery stairs), even during a match. A round on the main world puts those back as it ends. It restores the live match state before returning.

## Tune the match

The bundled [config.yml](src/main/resources/config.yml) holds the waves, events, weapons, enemies, perks, prices and
gold. To change a value, put only that key into the server's `plugins/Zombies/config.yml` and restart the game server.

A boss is an enemy kind with an entry under `bosses`; the comment above it in config.yml lists every key. Each move has
a kind (`slam`, `sweep`, `charge`, `leap`, `shockwave`, `grab`, `toss`, `projectile`, `roar`, `flare` or `debris`), a
wind-up that may be a range such as `20to44`, an active part and a recovery, a turn rate and lock, an aim lead, its zone,
damage, sound, cooldown and the phases and ranges it is picked in. `follow-ups` string it into the next move: the first
whose condition holds (`near`, `far`, `behind`, `dodged`, `holding` or always) and whose chance comes up plays after its
delay, with no recovery between, and a phase can replace a move's follow-ups, widen every delay and, with `combo`, add
one link to every string. A `feint` turns a move into another partway through its wind-up. Between strings `footwork`
circles the target, hops back after a run of strings and closes the gap on a target that stays far; `aggro` picks the
target by damage dealt, closeness and chance, and `reads` sees a dodge in a dart sideways or a sprint-jump and answers
a fighter close by who just started a reload with a fast attack at once, even mid-circle. `stance`, `weak-point` and `cheese` (debris and flare against fighters it cannot reach) complete it. With
`team-health` its health is fixed by the team's size, and its damage shares are of a fighter's 20 health points; without
it both grow with the wave. `difficulty` presses harder on Schwer and Albtraum: more health and damage, faster wind-ups
and shorter pauses between strings and links. A boss reports every blow that strikes its open core, breaks its stance
or is the riposte through `BossHost.impact`, which marks it with the api's `HitMarkers`, as `Enemies.strike` marks
every other blow. `max-hit` caps the share of a fighter's health any one blow takes,
after the difficulty. Its bar texts, phase titles and announcements are
`boss.<kind>.phase-<n>` in `messages.yml`. A boss with a BetterModel rig names its clips per move: `clip-lead-ticks`
starts the wind-up's clip that long before the strike, faster when the wind-up is shorter, so the clip's hit lands with
the move's; `hold-clip` and `active-clip` loop. Without a rig the telegraphs carry the fight alone. A move reaches only
fighters in the boss's room, and one above or below the boss only as a leap, projectile, flare or debris; a jump clears
a low blow from the jumper's own floor. A boss that has neither moved nor come a block closer to any fighter for
`reach-ticks` leaps at the open floor nearest them or throws its projectile, whatever the range, and with neither in
its phase walks on. The quest's timings, part items, rubble and
coins are under `quest`. The code lives in `game/boss`, and `Bosses` connects it to the waves. Kammer 7 opens the fight
with `BossFight.script`, which plays Exemplar 7's `breach` charge towards the arena's `quest.boss.charge` before
anything else; when the listener hears that move end, the gallery stairs come down, and once the boss's body is clear
of `quest.boss.chamber` and the wall the chamber caves in. `addsFrom` brings its brood out at `quest.boss.front`
instead of the windows.

The squad size is sampled at the start of each wave, and temporary deaths do not reduce it. `rewards` pays network coins
through the shared round summary, while gold stays in the match.

## Debugging

`/zdebug` forces a run's state, so a feature can be tested without playing up to it. It needs
`blockcraft.zombies.debug`, which operators hold and the `dev` group and above get through `blockcraft.*`. Every use goes
to the console as `[zdebug] <name>: <command>`, and the round line of a round in which one changed anything ends in
`, debug`, so balance work can leave it out. Subcommands that work on a position or on the caller's own fighter need a
player; the rest also run from the console.

| Subcommand | What it does |
| --- | --- |
| `info`, or none | Wave, phase, difficulty, situation, the run's multipliers, enemies alive and left, power, event, quest step and each boss's phase, health, current move and stance. In the lobby, what the next round is forced to. |
| `wave <n>` | Ends the running wave without its rewards, or the intermission, and starts wave `n` at once with its own scaling, kinds and boss. |
| `wave skip` | Removes the wave's enemies, so it clears as usual with its gold, coins and boon pick. |
| `boss <inferno\|exemplar7>` | Spawns that boss five blocks ahead, or where the caller stands if a wall is there. In an intermission the next wave starts first. |
| `boss phase <n>` | Drops the nearest boss's health just below phase `n`, which it enters with that phase's roar as soon as its current attack is over. |
| `boss kill` | Kills the nearest boss as a hit would, so Kammer 7 counts it as won. |
| `boss move <move>` | The nearest boss plays that move next on its own, whatever its range and phase. |
| `boss string <move>` | The nearest boss plays that move next with every link that follows it in its current phase. |
| `boss stance <0-100>` | Sets the nearest boss's stance to that percent; at 0 it collapses as soon as its attack is over. |
| `boss trace` | Toggles chat lines for the caller on every choice a boss makes: the move or step and why, its target and its stance. It changes nothing in the round. |
| `boss reload` | Reads `bosses` from config.yml again, as strictly as at the start, for every fight from the next on, in this round and those after until a restart; a file that is not YAML or a broken section is refused with its error, and a running fight keeps its moveset. |
| `quest <hook\|parts\|repair\|board\|ride\|breakout>` | On Silo 7, plays Kammer 7 up to that step as if the team had done the ones before it: the recording, every part found by the caller, the lift repaired, the lift called, the ride down at once for whoever is on the platform and every fighter within eight blocks of the caller, put onto it, and Exemplar 7's breakout at once instead of halfway down. Before the first wave `board` and later start one, since the boss needs a wave to be called. Fighters left on top are brought to the silo floor when the tunnel caves in. |
| `quest status` | Where Kammer 7 stands: the platform's count while the lift boards, when the ride arrives, and whether the stairs and the tunnel came down. |
| `power` | Turns the power on as the generator does, which also plays Kammer 7's recording. |
| `doors` | Opens every door and unlocks every room. |
| `gold <amount>` | Adds gold to the caller. |
| `god` | Toggles whether the caller takes damage, and so whether they can go down. It ends when they leave or the round ends. |
| `heal` | Full health for the caller, standing them up first if they are down or out. |
| `powerup <max_ammo\|double_gold\|instant_kill\|grenades>` | Drops that power-up at the caller's feet. |
| `grenades <n>` | Gives the caller `n` grenades, up to `grenades.max`. |
| `boon <boon>` | Grants the caller that boon. |
| `boons` | Opens a boon pick for the caller now. |
| `event <blood_moon\|power_outage\|bounty\|toxic_fog>` | Starts that event in the running wave, unless another one runs, an outage lacks power or the fog lacks a second open room. |
| `situation <key>`, `difficulty <normal\|hard\|nightmare>` | In the lobby only: what the next round plays, over the draw and the vote. |
| `spawn <kind> [count]` | Sends enemies of that kind in through random open windows as part of the wave, a boss ahead of the caller. In an intermission the next wave starts first. |

## Validate changes

```powershell
.\gradlew.bat :paper:zombies:test
.\gradlew.bat build
```

For MariaDB integration tests, set `BLOCKCRAFT_TEST_DB_PORT` and `BLOCKCRAFT_TEST_DB_PASSWORD` for an isolated test database.
In a Minecraft client, check a solo start, gun controls, a room purchase, power and upgrades, and a cooperative revive.
Check the weapon models, the enemies' headgear and the creature models with the resource pack applied. The creatures
need BetterModel, which the `zombies` service loads; without it, as under `runServer`, they stay plain mobs. The proxy kicks whoever declines
the pack, so its vanilla fallbacks show only before it loads.
The [arena playtest checklist](TESTING.md) covers every station, barricade, and player state.

To inspect a saved arena in the local 3D viewer, use the [map inspector](../../dev/map-inspector/README.md):

```powershell
uv run dev/map-inspector/map_inspector.py --maps zombies
```

After editing the running arena, run `/map save` first. The inspector reads `worlds/zombies`, not the running server's world.

The implementation references are recorded in [SOURCES.md](SOURCES.md).
