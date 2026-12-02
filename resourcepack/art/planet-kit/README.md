# Planet building kit

The kit has 32 cuboid modules: 11 for Kamino and 21 for the desert. `resourcepack/PlanetKitArt.py` generates them into
`resourcepack/src/assets/blockcraft/` under `sternenfront/kits/{kamino,desert}/`, and their Nexo definitions into
`nexo/items/blockcraft_starwars_planet_kit.yml`. [manifest.json](manifest.json) records every item route, its occupied
bounds, assembly offset, connectors and required supporting blocks. The PNGs here are software renders, not Minecraft
screenshots.

| Planet | Family | Modules |
| --- | --- | --- |
| Kamino | Ocean windows | Mullion, support rib, open corner |
| Kamino | Platform edges | Rim, corner, rail, light |
| Kamino | Storm wear | Drain, water streaks, leaking seam, worn panel |
| Desert | Roof and dome | Rim, corner, stepped terrace, stepped dome |
| Desert | Weathered plaster | Straight, return corner, repair patches |
| Desert | Recessed entrances | Deep reveal, outer frame, parked shutter |
| Desert | Shade and market | Awning, pole, canopy |
| Desert | Water infrastructure | Vaporator, cistern, pump |
| Desert | Power infrastructure | Local generator, distribution cabinet |
| Desert | Canyon and rock | Strata facing, ledge, cave edge |

## Placement

One block is 16 model units. The ground origin is model coordinate `(8,0,8)`, and the front faces `+Z`. The base
snap grid is 16 units. Structural window, wall, doorway, roof and shade spans are 32 units, so adjacent wall spans
sit two blocks apart on X. Equipment, weather overlays and poles use the smaller widths in the manifest.

The manifest gives connectors relative to the ground origin. For an unrotated module, divide a connector by 16 and
add the ground position to get its world position. To join modules, rotate their connectors around Y and make their
world positions meet. Corner return connectors end at `(14,0,16)`. Roof terrace and dome connectors use a 32 by 32
footprint, and rim strips repeat along X. Equipment outlets sit at `(8,4,0)` facing `+X` and inlets at `(-8,4,0)`
facing `-X`, so the pump outlet meets the cistern inlet.

The declared span is the reserved envelope, and `extents_units` is the measured size. Small lights and coping can
reach past the structural plane. `opening_xy_units` gives the clear opening in the frame. The deep doorway clears 22
by 30 units. The parked shutter clears 20 by 28 units, which is too low for a player under a solid lintel.

The canyon pieces are two-block facings and cave trim for block-built terrain, not terrain volumes. The dome is a
small roof accent. Repeat roof rims around native roof blocks instead of scaling the dome.

Nexo placements get native wall, floor, roof and terrain backing, glass behind ocean windows, and smaller colliders
for equipment and frame posts through `FurnitureSolids`. Doorways stay clear. Decorative water and canopy fabric stay
passable.

A raw `item_display` has no collision. Its model origin is `(8,8,8)`, so place it half a block above the ground
position, use `item_display: "none"`, and apply the yard half-turn cancellation once:

```mcfunction
summon minecraft:item_display 0 64.5 0 {Tags:["planet_kit_preview"],item_display:"none",Rotation:[180f,0f],item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"blockcraft:sternenfront/kits/desert/entrance_recess"}}}
```

For the assembled examples, divide `ground_offset_units` by 16, add the ground location, and add 0.5 to the display Y.

## Textures

Two animated atlases hold the materials. Only the water tile changes between frames, and the `.png.mcmeta` files must
stay next to the textures. Window openings get native glass through their collision recipes. Small indicators emit
level 5 light in the model, and the Nexo definitions add world light through `FurnitureSolids`.

## Regenerate

```sh
uv run resourcepack/PlanetKitArt.py
```

The generator validates routes, atlases, bounds, UVs, envelopes, connectors and openings, and renders every module
plus four assemblies. `./gradlew :resourcepack:generatePlanetKitArt`, part of `:resourcepack:regenerate`, generates
into a scratch directory, validates, and then updates the accepted assets. To stop before updating them, run:

```sh
uv run --project resourcepack --locked python resourcepack/assets.py generate planet
```
