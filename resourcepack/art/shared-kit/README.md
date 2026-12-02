# Shared military kit

The kit has 19 pieces and four surface variants, 23 item routes on three 64 × 64 atlases. Floor panels and low cover
come in clean, worn and scorched versions; the worn and scorched models reuse the clean geometry. `manifest.json`
records every route, Nexo ID, mesh bounds, scale, module pitch, ground anchor, connector, barrier core and assembly
placement. The PNGs here are software renders, not Minecraft screenshots.

## Generate

```sh
uv run resourcepack/MilitaryKitArt.py
```

`--pack`, `--output` and `--nexo` write into other directories. The generator reuses the geometry and rasterizer of
`ObjectiveArt.py` and validates bounds, UVs, texture sizes, routes, Nexo IDs and barrier placement. The Gradle task
`generateMilitaryKitArt` is part of `:resourcepack:regenerate`. To generate and validate a scratch copy without
changing the accepted assets, run:

```sh
uv run --project resourcepack --locked python resourcepack/assets.py generate shared
```

## Assemble scenery

Place item displays with `item_display: none`. Model coordinates `(8,8,8)` are the ground anchor, and the front is
+Z. Apply the yard half-turn cancellation once. Apply the manifest scale yourself. The frame and panel use 2, and
the other pieces use 1.

Floor pieces tile at one block and need full vanilla blocks right below their anchors. They add no raised collision.

Cover joins at one-block intervals, and the corner return occupies the preceding Z cell. The frame is 3 × 3 × 1
blocks with a 1 by 2 block opening. Its barrier cores fill both jambs and the lintel and leave the opening clear.

The engine is two blocks long. Machinery has one barrier core inside its housing, and hoses, clamps, pistons and
projections have no collision. The wall, ceiling and landing lamps and the warning beacon have interaction boxes but
no collision. Align the wall lamp's `wall_back` connector with a wall and the ceiling lamp's `ceiling_mount`
connector with the ceiling.

## Blast door

Install `nexo/items/blockcraft_starwars_shared_kit.yml` with the other Nexo items. Place
`blockcraft_shared_blast_frame` and `blockcraft_shared_door_closed` at the same ground position and yaw. They are
separate furniture entities. The frame's interaction box covers one jamb so it does not catch clicks in the opening.

The closed panel uses Nexo's `Mechanics.furniture.door` with `is_sliding: true`, `toggle_hitbox_on_open: false` and
`delay_hitbox_toggle: false`. When open, the panel rises two blocks into the lintel and its Y scale drops from 2 to 1.
`FurnitureSolids` opens and closes the native collision. `door_open` and `door_jammed` are static visual variants.
Authored doors start closed after a restart.
