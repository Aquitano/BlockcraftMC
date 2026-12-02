# EnderGames

EnderGames for the `endergames` group: survival games in a world nobody has seen before, with kits that have
abilities. Up to `players.max` play; `players.min` start the lobby countdown. Every key named below is in
[config.yml](src/main/resources/config.yml).

## The world

Every round plays in a vanilla overworld generated for it and thrown away when it closes, so the service needs no world
template. The dimensions `endergames:runde` and `endergames:runde-2` take turns. The seed is one of `world.seeds`, each
with the centre the border goes round. The plugin puts the border `world.radius` blocks around the centre and loads
every chunk inside while the lobby, or the previous round's summary, waits. The sidebar shows whether the world is
ready. A countdown that runs out first starts again from `countdown.start` once it is. Time and weather stand still at
day, phantoms, patrols and traders do not spawn, and portals lead nowhere.

## The round

Everyone starts on the start island, an island of end stone floating over the centre. They stand frozen for
`countdown.freeze` seconds with chests of starter loot and an ender chest each with better loot
(`start-island.ender-chests`), which vanishes once emptied. Nobody is hurt for `countdown.protection` seconds, so the
jump down is safe. Then the island crumbles, and whoever is still on it floats down with Slow Falling. The fight runs
for `countdown.round`; the last player alive wins, otherwise it is a draw. Every player gets a compass
`countdown.tracker-after` seconds into the fight, and from `world.shrink-after` the border closes to
`world.final-radius` by the end of the round.

- Ender chests wander the map, each marked by a beam of particles, with fresh loot at each new spot (`enderchests`).
  They cannot be broken or blown up. Potions in them heal, and splash potions harm. Ender chests players place drop
  nothing.
- Every `swap.min-seconds` to `swap.max-seconds` two random players trade places, and everyone is told.
- Placed TNT lights itself, enchanting tables need no lapis, and a dead player drops all their experience. Combat is
  1.8-style (`pvp.legacy-combat`).

## Kits

Players pick a kit with the hotbar's kit item in the lobby. The price of each is `kits.<key>` in coins, 0 is free, and a
purchase is a `bc_unlocks` row `endergames.kit.<key>`. A player who picks nothing plays Barbar. `kit/Kit` says what each
starts with, `kit/KitAbilities` what it does, `kit.<key>` in `messages.yml` what the player reads, and `abilities` in
the config the numbers, with health in half hearts.

## Testing

`./gradlew :paper:endergames:build` runs the unit tests. In a client, check that the world finishes loading before the
first countdown runs out, the start island's chests open only after the freeze, the jump does no harm, the island
crumbles at the end of the protection, ender chests move after being opened, swaps teleport both players, each kit's
ability, the border shrink, and the win. The next round plays on the same server in a new world.
