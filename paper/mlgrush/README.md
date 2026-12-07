# MLG Rush

`paper/mlgrush` runs 1v1 matches in the `mlgrush` group. Each player gets a knockback stick, refillable terracotta and a
wooden pickaxe. Two players start the countdown, and later arrivals watch. Breaking the enemy bed scores once and resets
both players and the arena. The first player to reach `score-target` wins, and leaving an active match forfeits it.

Hits knock back as in vanilla, with any item, and deal no health damage. `kit.knockback-level` is the stick's Knockback
enchantment. Stats are in `mlgrush_stats`.

After a match both players can request a rematch, and the arena resets without a restart. When an opponent leaves, the
server fills the seat from non-vanished spectators in arrival order.

## Maps

On first start, MLG Rush writes `plugins/MLGRush/maps.yml` with six procedural maps. Unlike `config.yml`, this file stays
in the data folder. Bundled maps missing from it are added, and existing definitions, disabled flags and the selection
are kept. Set a map's `enabled` to false to exclude it.

With `selection: random` the lobby votes among the enabled maps before each match, and staff decide with
`/forcemap <key>`. Set `selection` to an enabled key and restart to play that map every match without a vote.

A definition must name its geometry and all three materials. Empty pools, unknown or disabled selections, unsafe
materials and invalid geometry fail startup with the map key.

- `bridge-length` is 3 to 100, `bridge-width` is 1, 3 or 5, and `base-radius` is 3 to 8. A base radius is half its side
  length rounded down.
- Materials must be full solid blocks from the bundled pool.
- `base-width` is an odd width within the base's full diameter, and defaults to that diameter.
- `center-gap` defaults to zero and removes a centered stretch of bridge.
- `segment-length` and `segment-gap` default to zero. Set both to positive lengths for separated bridge segments.

Build and void bounds in `config.yml` are shared by all maps.

## In Duell

Duell also offers MLG Rush as a mode; see [Duell](../duell/README.md). Both use `paper/api`'s `game/rush` for maps,
equipment, knockback and scoring.

- Duell matches count only in `duell_stats`, and standalone matches only in `mlgrush_stats`.
- Duell's settings live under `mlgrush` in its config, with its maps in `plugins/Duell/rush/maps.yml`. A Duell map vote
  takes priority over that file's `selection`.
- The hotbar order a player picks in the layout menu is a player setting, so it also holds in Duell. There, a right
  click on the mode's tile in the vote menu opens the same menu.
