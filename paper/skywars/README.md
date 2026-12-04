# SkyWars

Solo SkyWars for the `skywars` group: everyone on their own island over the void, the last one standing wins. Up to
`players.max` play; `players.min` start the lobby countdown. Every key named below is in
[config.yml](src/main/resources/config.yml).

## The maps

Three maps, **Wolkenhain**, **Frostspitze** and **Wüstenwind** (`map/Theme`), are built in code when the round starts
into the world `skywars:inseln`, which every round creates empty, so the service needs no world template. The lobby
votes with the hotbar's vote item, and staff decide with `/forcemap <map>`. Each map draws from its own seed, so it is
the same in every round.

All three share one layout (`map/ArenaBuilder`): twelve spawn islands in a ring, each with a glass cage and three
chests, four semi-middles between them, and the middle with an enchanting table that brings its own lapis.

## A round

1. When the countdown runs out, the map is built and the players are spread round the ring in their cages with their
   kit. They wait `countdown.freeze` seconds, in which nobody is hurt and nothing is used, thrown or placed.
2. `countdown.refill-after` seconds later every chest that still stands is filled anew.
3. From `countdown.border-after` seconds the border closes on the middle to `arena.final-radius` by the end of the
   round.
4. After `countdown.round` seconds the round ends in a draw; otherwise the last player alive wins.

Below `arena.void-height` a player dies at once, the kill credited to whoever hit them last. Players build and break
anywhere inside the border up to `arena.build-height`. Combat is 1.8-style (`pvp.legacy-combat`). Stats go to
`bc_skywars_stats`.

A spawn island's three chests each roll from their own table, so nobody starts without armour, a weapon or blocks. The
comment on `chests` in the config covers the tables.

## Kits

Players choose an item kit in the lobby with the hotbar's kit item. `kit/Kit` says what each holds and `kits.<key>` in
the config its price. A kit at 0 is free, and the others are bought once and kept in `bc_unlocks` as
`skywars.kit.<key>`. Whoever picks nothing plays Standard.

## Testing

The module has no unit tests. In a client, with `/start` to shorten the lobby, check the vote, kit choice and purchase,
the cages opening, the chests' loot, the refill, the border, a void death crediting the last hitter, the win, and a
second round on the same server.
