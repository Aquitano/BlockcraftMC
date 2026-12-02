# Lobby furniture

`items/blockcraft_props.yml` defines the props whose models and textures `resourcepack/PropArt.java` generates with
`./gradlew :resourcepack:generateProps`. The market, Halloween and quest-board furniture has its own
[guide](IMPORTED_MODELS.md).

The network resource pack contains the models. Nexo's own pack generation and dispatch are off, so only the proxy
sends a pack. Each item sets `Components.item_model`.

## Stage the licensed plugin

Supply your Nexo jar when staging plugins:

```powershell
./gradlew stagePlugins -PnexoJar=C:/path/to/Nexo.jar
```

`BLOCKCRAFT_NEXO_JAR` works when the Gradle property is absent. The jar stays outside git. `stageNexo` copies the jar,
item definitions, settings and model assets into `build/nexo`, and `stagePlugins` copies that into
`build/docker/paper/nexo`. Local `:paper:runServer` uses it too. Without a jar, staging still copies the definitions
and assets, but no furniture appears at runtime.

## Place furniture

Every map reads `blockcraft/scenery/furniture.yml` in its world bundle. The shared waiting lobby also reads
`worlds/waiting-lobby/furniture.yml`. A position names the air block above the floor, and Nexo centers the model
there. `yaw` is the direction the model's front faces, as for a player: 0 south, 90 west, 180 north, 270 east. Turn
it away from the wall behind it.

```yaml
placements:
  bench:
    item: blockcraft_timber_bench
    at: {x: -195, y: 47, z: -307}
    yaw: 180
    variants:
      winter: blockcraft_winter_bench
```

`during` limits a placement to calendar occasions. `groups` limits it to server groups. `variants` picks the first
matching occasion, otherwise `item` stays. Occasions follow `/event` and the network calendar.

The stall and tree have barrier hitboxes and set `fallback-block` and `fallback-height`, so a client without the pack
sees solid vanilla blocks there. Other models fall back to their vanilla item material, which a client sees only
until its pack loads. Both bench variants have seats. The definitions set `properties.cullable: false`, because
Nexo's culling would otherwise reset the hidden model that keeps the seats working for players without the pack.

Placements are recreated on startup and when their season changes. The service removes them before `/map save`,
restores them afterwards, and stops players from breaking them. Restart the server after editing the placement file.

## Seasonal blocks

Each lobby's `seasons.yml` defines inclusive `min` and `max` coordinates under `snow`, `freeze` and `keep-clear`.
Winter snow covers exposed surfaces within `snow`. Exposed source water within `freeze` becomes ice. `keep-clear`
excludes positions from every change, including decorations.

`decorations` places its `to` block data at `at` while any listed `during` occasion is active. Its `from` value must
be air. `snow-layers` is the depth of the deepest drift; the cover varies between one layer and that depth, the same
on every load. The waiting island also sets `snowfall-radius`.

Season changes, shutdown and map publication restore the original blocks, and a block a builder changed is kept.

On a local test network, `/event winter advent` turns on snow, ice and Christmas decorations. `/event none` restores
the ordinary map, and `/event auto` returns to the calendar.

## Physical scenery

`FurnitureSolids` follows Nexo placement and removal. Generated `blockcraft_collision` recipes give structural pieces
native backing blocks or glass. Smaller equipment and static actors get invisible shulkers with AI off, held at the
authored coordinates by empty display anchors. A raw item display has no physics.

The service keeps the previous block data, shares ownership where furniture overlaps, and restores only blocks that
still match its placement. Saving a map clears furniture and its collision before publishing, then recreates them.
Furniture with authored Nexo barriers gets matching native cores. Imported recipes are edited by hand in
`items/blockcraft_imported.yml`.

## World lighting

Generated luminous furniture declares `Mechanics.furniture.lights.lights`. `FurnitureSolids` places matching native
`LIGHT` blocks, using an adjacent air cell when the spot is blocked. Overlapping lights take the brightest level.
Removal restores the previous block unless a builder changed it. Lobby lanterns and candles use the same service.

The kit generators also write unlit model variants. `FurnitureSolids.power` switches the model state and the light
together. Sternenfront's [map circuits](../paper/sternenfront/README.md#field-objectives) connect lights and doors to
objective props.
