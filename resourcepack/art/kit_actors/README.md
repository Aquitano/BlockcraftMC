# Utility droids and desert wildlife

`KitActors.py` generates six voxel actors. The utility droids share one 64×64 atlas and the wildlife shares another.
All actors face north, along negative Z, with the root on the ground beneath the torso. One block is 16 rig pixels.

| Actor | Height in blocks | Width × depth in blocks | Bones |
| --- | ---: | ---: | ---: |
| Astromech | 1.3125 | 1.125 × 0.64375 | 6 |
| Gonk | 1.3125 | 0.8125 × 0.70625 | 4 |
| Mouse droid | 0.5 | 0.7 × 0.90625 | 6 |
| Bantha | 2.5 | 2 × 3.1875 | 8 |
| Dewback | 1.6875 | 1.5 × 4.6875 | 9 |
| Womp rat | 0.9375 | 0.5625 × 2.40625 | 10 |

The sizes are the rest pose, including horns, ears, feet and tails. The dewback's blanket, seat and pommel are a
separate `saddle` bone; leave out its geometry for an unsaddled dewback.

## Generate

```sh
uv run resourcepack/KitActors.py
```

The generator validates its output on every run, and `--no-renders` skips the preview images. To generate and
validate a scratch copy without changing the accepted assets, run:

```sh
uv run --project resourcepack --locked python resourcepack/assets.py generate actors
```

It writes:

- static and bone models, item definitions and the two atlases under `sternenfront/kits/actors/` in
  `resourcepack/src/assets/blockcraft/`,
- six source rigs as `resourcepack/bettermodel/kit_*.bbmodel`,
- BetterModel item routes as `resourcepack/src/assets/bettermodel/items/model/kit_*.json`,
- Nexo definitions in `nexo/items/blockcraft_starwars_kit_actors.yml`,
- a manifest, validation report and previews under `resourcepack/build/kit_actors/`, which Git ignores.

The manifest records bounds, scales, bones, pivots, anchors, clip timing and interaction sizes.

## Placement

The `StarWarsModels` plugin places passive `kit_` actors from `scenery.exhibits` in its configuration, with `kind`,
`x`, `y`, `z`, optional `yaw`, and `animation` (`idle` or `walk`). Its README has an example. Stage the rigs in
`BetterModel/models` as `kit_astromech`, `kit_gonk`, `kit_mouse`, `kit_bantha`, `kit_dewback` and `kit_womp_rat`.
`verifyBetterModel` checks their routes before packaging.

The utility droids have `idle`, `walk` and `turn` clips. Wildlife also has `attack`, `damage` and `death`. The clips
are visual only. `turn` does not steer an entity, and `attack` deals no damage.

Each bone's scale is `max(1, largest distance from its pivot / 16)`, and its native coordinates are
`(source - pivot) / scale + 8`. The manifest records each scale and pivot. A display adapter must restore both, since
the bone items alone are not positioned.

For a static actor, use the manifest's `static_item` in one item display with its `display_scale`. The static scale is
1 for the droids and womp rat and 2 for the bantha and dewback. The optional Nexo IDs are `blockcraft_kit_<id>`.

## Collision

Raw item displays have no collision. The Nexo versions have interaction regions and body collision through
`FurnitureSolids`. The manifest's interaction width covers tails and horns, so it is too broad for a damage hitbox;
use the body anchors instead. The rigs have no BetterModel `hitbox` bone, and the saddle anchor does not implement
riding. Movement collision, damage hitboxes and mounting belong to the runtime that animates the actor.
