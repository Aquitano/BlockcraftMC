# Playtest Zombies

Join a local Zombies server with a disposable database through `/play zombies`, and run `/setup check` before starting.
For a short mechanics check, override these keys in the server's Zombies `config.yml`. A short run checks transitions
and the boss, not the balance of a full match.

```yaml
countdown:
  intermission: 5
waves:
  total: 3
  boss-every: 3
```

The [`/zdebug` table](README.md#debugging) reaches most states below without playing up to them.

## Außenposten route

The courtyard starts open, and copper doors connect it to four wings. Coordinates are relative to `origin`, which
defaults to world `(0, 96, 0)`.

| Area | Door price | Station position | What to check |
| --- | ---: | --- | --- |
| Courtyard | Open | Armory `(-4, 0, 12)` | Buy every gun, replace a held gun, buy ammo, and refuse duplicate purchases. |
| Courtyard | Open | Armor `(4, 0, 12)` | Buy iron, then diamond armor. Refuse a third upgrade. |
| East depot | 500 | Mystery box `(36, 0, -10)` | The rolled gun is one the player does not own, and only the buyer can take it. After the timeout it sinks back without a refund. |
| North workshop | 750 | Upgrade `(10, 0, -36)` | Refuse upgrades before power. After power, upgrade and refill the selected gun once. |
| South generator room | 1,000 | Power `(-10, 0, 36)` | Turn on power for the team. Refuse a second payment. |
| West clinic | 750 | Perks `(-36, 0, 10)` | Refuse purchases before power. Check each perk. |
| West clinic | 750 | Team revive `(-36, 0, -10)` | After power, recover downed and bled-out teammates. Refuse payment when nobody needs help. |

Check the floating labels on doors and stations, and that the power lights the bulbs outward from the generator. Read
the five notes: the first read of each pays coins. A purchase with too little gold, or after walking away from an open
shop, spends nothing.

## Barricades and combat

1. Enemies spawn inside the enclosed rooms, break the boards and walk through. They never teleport into the courtyard,
   and players cannot enter the spawn rooms.
2. Sneak at a broken window without nearby enemies: the boards return, and repair gold stops at the per-wave limit.
   With an enemy nearby the repair stops.
3. Walk, sprint and jump into a window without boards: it stops you as a wall does while enemies still climb through.
   A knife swing at the opening still hits a zombie in it.
4. Fire every gun at body and head height. Check wall obstruction, spread, range, empty magazines, finite reserves and
   the hit markers. Without the pack only the marker sounds play.
5. Start a reload, then buy ammo or an upgrade. The pending reload does not change the refill.
6. Collect each power-up. A wave drops at most two.
7. Let an Exploder come close. Shoot one before it goes off and nothing explodes. The blast of another throws you back.
8. Let the last fighter die on the final wave. The result stays a loss without rewards or another wave.

## Special enemies

Each kind joins the mix at its `first-wave`. To meet one early, set its `first-wave: 1` and a high `weight` in
`enemies`, or use `/zdebug spawn <kind>`.

- Kriecher: half-size zombies in threes, each counted once in the wave.
- Schildträger: shots from the front deal a quarter of their damage, unless they are headshots.
- Frost-Zombie: its aura slows you and ices the screen, but never deals freeze damage.
- Brandstifter: it backs away and lobs a Molotov whose fire hurts only while you stand in it.
- Elektro-Zombie: its zap jumps between fighters standing close together.
- Brüter: four Kriecher burst out when it dies, and the wave clears only after they die.
- Schattenläufer: it stands still while you look at it and rushes you once you turn away.

## Wave events

`/zdebug event <event>` starts one during a wave; `/zdebug power` and `/zdebug doors` meet the outage's and the fog's
conditions. Each event shows a title and its goal in the sidebar under EREIGNIS until it ends.

1. Blutmond: the sky turns red, enemies move faster, and each kill pays double gold. The sky returns after the wave.
2. Stromausfall: needs power. Perks, upgrade and team revive refuse during it. Sneaking at the generator fixes it, and
   an unfixed outage ends with the wave.
3. Kopfgeld: one enemy glows. Killing it pays a bonus, and an unclaimed bounty expires.
4. Giftnebel: needs a second open room. The gas in your room hurts until you leave it.
5. Boss and hound waves never get an event, and no wave gets two. Lose the round during each event: the sky, the
   lights and the enemy names return to normal.

## Kammer 7 on Silo 7

Play Silo 7 with `/forcemap silo7`. `/zdebug quest <step>` reaches each step, and `/zdebug quest status` shows the
lift's state. Walking to a part and sneaking at the lever post still need playing once.

1. On Außenposten, buying the power plays no recording and shows no KAMMER 7.
2. On Silo 7, buying the power plays Dr. Winter's recording, and three parts float over lecterns outside the yard and
   the silo. A second run puts them elsewhere.
3. Each part found raises the count for the team. Clicking the lever post before all three names the missing parts.
4. With all three, sneak at the post to repair the lift. During an outage the repair waits.
5. Call the lift. It leaves only with every standing fighter on the platform, and stepping off stops the countdown.
   A downed fighter on the platform rides down, one beside it stays on top.
6. Halfway down, Exemplar 7 breaks out and the gallery stairs come down. At the bottom, the tunnel caves in behind the
   riders. Nobody can climb back to the gallery, and no invisible wall stands along the silo wall.
7. From the departure until the fight ends, nothing spawns and no wave or intermission clock runs.
8. A teammate who bleeds out during the fight returns at the 70 % roar in front of the tunnel.
9. Killing it ends the run as a win, logged as outcome `quest`. The first kill per player pays the secret's coins once.
   A team wipe during the fight is an ordinary loss.
10. Break out on the editable main world and run `/map save`: the saved wall, grate, hoist, tunnel and stairs are
    intact while the round keeps them broken, and all of them stand again after the round.

## The bosses

`/zdebug boss <inferno|exemplar7>` calls a boss, `/zdebug god` keeps you up, and `/zdebug boss trace` prints each of
its choices. Play each move with `boss move <move>` and each string with `boss string <move>`:

- Every wind-up draws its zone and fills it as the strike lands. A late sidestep still dodges.
- After each attack the back opens with a chime, and hits from behind deal more.
- `boss stance 0`, then let an attack finish: it collapses, and the first knife stab into its back is a riposte.
- A boss on a perch it cannot reach leaps down or throws its projectile within about three seconds.
- Exemplar 7's `dodged`, `reads a reload` and `gap closer` show in the trace after a sprint-jump out of a slam, a
  reload close to it, and standing far away.
- `boss phase 2` and `boss phase 3` play the roars, and each phase adds its moves and links.
- `/zdebug boss reload` after changing the server's config.yml applies the change to the next fight.

## Player states

| Setup | Expected behavior |
| --- | --- |
| One player | Quick Revive saves the player once and is consumed. |
| Two to four players | Enemy counts scale with the squad at each wave's start. A temporary death does not reduce it. |
| A downed teammate | Holding sneak nearby fills revive progress. Moving away resets it. |
| A teammate bleeds out | The player spectates until the next intermission, loses perks, and keeps weapons, armor and gold. |
| A player joins during combat | The player watches and cannot affect the team. |
| A fighter leaves | The player records a loss, and the next wave uses the smaller squad. |
| A clear or team wipe | Rewards, stats, sidebar and recap agree. The next round starts on closed doors, intact boards and dark lights. |
| Without the pack | Guns, menus and enemies stay readable through vanilla items and headgear. |
| With the pack | Check every weapon in first person, third person and the hotbar, and every enemy's headgear. |

Run `/map save` during a match after opening a door and breaking a barricade. The live match keeps those changes, and
after a restart the template has closed doors and intact boards.
