# BedWars

`paper/bedwars` is a port of [rewi-bw](https://github.com/Marfien/rewi-bw) under its Apache 2.0 licence (`NOTICE`).
Four teams of two collect bronze, iron and gold from the map's spawners and buy from the shop (`shop` in its
`config.yml`). Stats, coins, XP, achievements and spectating are the network's own.

## Maps

The lobby is the `worlds/bedwars` template like any other [map](../../README.md#maps). The round maps live inside it,
one directory per map under `blockcraft/BedWars/maps/<key>/`:

- `map.yml` holds its name, border, spectator spot, shops, spawners, team spawns and beds.
- `world/` is the map's dimension folder.

A round copies the voted map to `dimensions/bedwars/<key>` and loads it as the world `bedwars:<key>`. When the round
closes, the server copies the map anew in the background for the next round.

## Editing

`/setup lobby ...` places the lobby's spots, kept with `/map save` like every plugin's.

`/setup map <key> edit` loads a map of the pool, or an empty one for a new key, and takes the builder there. Standing in
it, `spawn`, `bed`, `shop`, `spawner`, `spectator`, `border`, `name` and `icon` change its `map.yml` at once, and `info`
names what is still missing. `save` copies the world back into the pool, and `/map save` then publishes the lobby with
its pool. A map is in the vote once nothing is missing for the teams `config.yml` plays with.

A map open for editing stays out of votes and forced choices; restart the server after saving to use it in rounds. The
map of a running round can be neither opened nor saved until that round closes.

To try a map alone, `/forcemap <key>` and then `/start solo`, which starts the round with one player.

## Which maps are in the vote

- `era: og` in a `map.yml` marks a map of the old server. The vote draws only from those while the OG occasion is on
  (`/event og` on the proxy), and only from the others otherwise, unless that set has no playable map.
- `always: true` puts a map into both votes, as for Castle, Guardians and Ruins.
- `/forcemap` takes any map.

## Knockback-stick appearances

BedWars, MLG Rush, Duell's MLG Rush mode and Knockback FFA share one stick appearance, chosen in the lobby's Extras menu
or BedWars' stick menu and stored under `bedwars-stick`. Every appearance is a vanilla stick with the same combat
properties, and their pictures need the resource pack.
