# Knockback FFA

`paper/knockbackffa` runs continuous knockback combat in the `knockbackffa` group. Players fight on islands, a ring or
crossroads in an empty world, join at once and respawn after each fall. There is no round timer, winner or recap, and
no replay.

## Commands

- `/play knockbackffa` joins from another server. The lobby navigator has the same entry.
- `/ffa spectate` watches unseen with the spectator hotbar, and `/ffa play` rejoins the fight. Leaving vanish or staff
  mode also lands in spectator mode.
- `/hub` returns to the lobby.
- `/stats [player]` shows kills, falls and earned coins. `/top kills` shows the kill leaderboard.

## Combat and rewards

Every player gets a knockback stick in the shared appearance chosen in the lobby's Extras menu or BedWars' stick menu.

Everyone fights with the same kit, which changes for all active players every `kits.interval-seconds` (`FfaKit`). The
change takes back thrown projectiles and hands out the new kit without a respawn. The kits are the plain stick, a
stronger stick, a bow, snowballs, a fishing rod, a grapple and ender pearls. The grapple pulls only once its bobber
rests on the ground.

Projectiles never deal damage. Arrow, snowball and rod hits credit the shooter like a stick hit and knock back as in
1.8. Pearl hits credit nobody.

The last hit within `hit-credit-seconds` earns a kill when the victim falls. Every death resets the victim's streak.
Leaving or switching to spectator while recently hit counts as a death. For `spawn-protection-seconds` after a spawn
nobody can hit the player, until the player lands a hit.

The same attacker and victim earn `rewards.kill-coins` only once per `rewards.same-player-cooldown-seconds`, even
across a reconnect. Kills and falls still count during the cooldown. Stats are in `knockbackffa_stats`.

`launch.enabled` launches active players together every `launch.interval-seconds`.

## Arena rotation

`rotation.enabled` and `rotation.interval-seconds` control the switch between arenas. The timer pauses while nobody
plays. The switch keeps scores, streaks and reward cooldowns, clears hit credit and projectiles, and respawns active
players with fresh spawn protection.

## Testing

`./gradlew :paper:knockbackffa:build` runs the scoring tests. Client checks need at least two accounts:

- Knock a player off, fall without a hit, and leave while recently hit. Check attribution and streak reset.
- Lower `kits.interval-seconds` and go through every kit: bow, snowball and rod hits credit the kill, the grapple
  pulls only from a grounded bobber, and a pearl thrown before a fall does not land after the respawn.
- Check spawn protection, `/ffa spectate`, `/staff`, vanish and freeze.
- Repeat a kill before and after the reward cooldown. Enable the launch event and check its countdown.
