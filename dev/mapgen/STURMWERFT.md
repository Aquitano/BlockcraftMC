# Sturmwerft generator reference

`python3 -I dev/mapgen/sturmwerft.py` validates the geometry and writes functions and arena metadata to
`build/mapgen/sturmwerft`. It does not start a server or update a saved world. `build()` returns the combat and scenery
builders for checks in memory. The scenery functions run after the combat function, in the order `functions.txt`
lists, and each holds at most 30,000 commands so the detailed ship hulls fit the command execution limit.

## Circulation

The play area is `[-100, 50, -150, 100, 144, 145]`, the world border is 768 blocks, `death-y` is 60 and the sea is at 56.
The world border includes the offshore city and the fleet; the play area keeps the combat and replay bounds.

The northern road extensions join the promenade at deck level 64. Five-wide stairs at x=-32 and x=32 rise from floor 65
at z=-80 to floor 82 at z=-97, and two inner stairs at x=-12 and x=12 return to the northern post. The ship holds an
engine room, an assembly room and a connecting passage at floor 82.

The southern workshop, control hall and cargo room have floor 80 and occupied space through y=88. The skybridge crosses
z=110. Five-wide stairs at x=-32, x=0 and x=32 rise from floor 65 at z=64 to floor 80 at z=79. The side stairs also enter
the outer rooms from the north, and the central stair enters the control hall. Each faction's route runs through its
nearest outer room and returns by the central stair toward the southern post.

The eastern glass gallery joins the northern and middle posts, and the western service catwalk joins the middle and
southern posts. All posts keep both direct approaches.

## Lighting

Sea lanterns, shroomlights and ochre froglights light the architecture. It uses no fullbright displays or invisible light
blocks. The ships keep their source lighting, invisible light blocks included.

## Fleets

`fleets.py` builds the ships above both maps: on Sturmwerft a carrier, two frigates and three distant ships, on Tessar a
carrier, a frigate and three distant ships. Their footprints leave all six landing cylinders open to the sky. The ships
are saved blocks, so they add no display entities or recurring tasks. `CREDITS.md` credits the source geometry.

Sturmwerft includes its fleet when regenerated. `python3 -I dev/mapgen/fleets.py` also writes both formations as a
datapack under `build/mapgen/fleets`, with `fleets:sturmwerft` and `fleets:tessar`, chunk-loading lists and a bounds
manifest. Apply the Tessar function to a copy of its existing world to keep the hand-built terrain.

## Sea effects

`environment.sea` lists nine tower supports, each with its centre `at` the water surface (y=57.05) and its waterline
`radius`. A map without these entries has no sea effects. `presentation.sea` in Sternenfront's `config.yml` tunes them.
The effects add particles and sound near viewers without changing water blocks or loading chunks. The surf recording's
source is in `resourcepack/audio/ocean/sources.json`.

## Equipment props

`environment.props` holds the placements from `yard_props()`. Each entry has a snake-case `kind`, an `at` string with
`x y z yaw`, and a `scale` between 0.5 and 1.5, 1.0 by default. The y coordinate is the visible base, including half-block
slab tops. Yaw 0 faces south along +Z, 90 west, 180 north and 270 east.

| Area | Count | Equipment groups |
| --- | --- | --- |
| Engine room | 8 | Couplers and cabinet panel at the copper work shelves, engine on the low service bench, three terminals, spare cargo |
| Assembly | 7 | Engine cradle at `41 85 -116`, terminals, coupler, staged cargo, repair droid |
| Workshop | 6 | Repair station at `-77 82 109.5`, terminals, coupler, cabinet panel, spare cargo |
| Control hall | 14 | Four perimeter desks, cloning equipment at the north desk, two consoles at the central table, cabinet panels, service terminals |
| Freight hall | 7 | Six cargo groups on four lit pallets, with fronts toward the working aisles, and one container panel |

Northern console work surfaces end at y=84. Southern perimeter consoles and the repair station stand at y=82, and the
central control table at y=83. Freight-hall cargo uses scale 0.9 or 1.0 and stays within its pallet.

Models use `sternenfront/yard/<kind>` with `ItemDisplayTransform.NONE` and no model display transforms. Their ground
origin is model coordinate `(8,8,8)`, and every element fits a 2 by 1.5 by 2 block envelope at scale 1.0.
`YARD_PROP_BOUNDS` records bounds relative to that origin, including element rotations. The cargo model has depth
-0.6875..0.125 before yaw and the wall panel -0.09375..0.075; panel placements account for this so their backs meet solid
cabinet faces.

### North control-hall cloning desk

The desk on the bench at x=6..13, z=94..95, top at y=82, holds an adult clone tank, a rack of three incubation vessels, a
DNA sample pedestal and the existing console. All four face south. Sea lanterns replace the bench blocks at `8 81 95`
and `12 81 95` below the models.

| Kind | `at` | Scale | Maximum authored bounds in model units | Relative bounds at scale 1 |
| --- | --- | --- | --- | --- |
| `clone_tank` | `7.4 82 95 0` | 1.5 | `[0,8,0]..[16,32,16]` | `[-0.5,0,-0.5]..[0.5,1.5,0.5]` |
| `gene_archive` | `9 82 95 0` | 0.8 | `[2.4,8,2.4]..[13.6,21,13.6]` | `[-0.35,0,-0.35]..[0.35,0.8125,0.35]` |
| `console` | `10.5 82 95 0` | 0.8 | Existing exported bounds | `YARD_PROP_BOUNDS["console"]` |
| `embryo_rack` | `12.5 82 95 0` | 1.0 | `[-4,8,1.6]..[20,22.4,14.4]` | `[-0.75,0,-0.4]..[0.75,0.9,0.4]` |

### Prop validation

All standing equipment rests on solid work surfaces, and panels have solid backing across their width and height. The
generator rejects model intersections, overlapping props, unsupported bases, and bounds that enter a player's body at
any standing position reachable by ordinary floors and stairs. It then treats the rotated bounds as solid blocks for the
circulation, interaction, board, cover, landing and crane checks. These barriers exist only in validation.

## Controls

| Control | Switch blocks | Affected blocks or volume | Permanent alternate passage |
| --- | --- | --- | --- |
| Bulkhead | `-4 84 -114`, `4 84 -114` | x=0, y=83..86, z=-112..-108, initially air | x=-12..12, z=-122..-118, floor 82 |
| Vent | `-71 82 100`, `-60 82 100` | Center `-65.5 81 103.5`, runtime volume extends 3 along x, 2 along z and y=80..84 | Workshop passage at z=110, floor 80 |

All four switches face south and have solid supports on their north sides. The generator checks a reachable stance
within five blocks and a clear ray to each switch centre with the bulkhead closed and the vent volume excluded.
Authored spawns and route endpoints avoid both hazards.

## Secret locations

The receiver is the note block at `-58 84 -128`, in the ship's maintenance alcove, which opens south into the engine
room. The standing position `-57.5 83 -125.5` faces it.

The inspection course runs west to east under a fixed maintenance crane north of the ship passage:

```yaml
receiver: "-58 84 -128"
inspection-course:
  lane: [-27.0, 77.0, -134.0, 23.0, 91.0, -129.0]
  pit-y: 80.0
  gates: [-21.0, -16.0, -11.0, -6.0, -1.0, 4.0, 9.0, 14.0, 19.0]
  board: "-23.5 87 -126.5"
```

The board floats above its plinth beside the western approach. From the ship's northern bypass, the western spur leads
to the start at `-23.5 83 -131.5`. The course crosses fixed quartz platforms east along z=-131.5, with two-block gaps and
at most one block of height change, and finishes at the eastern return deck near `21.5 83 -131.5`. The pit has floor
77, and its two stairs at x=-18 and x=15 rise south from z=-129 to z=-125 and return to the ship at z=-124. The course is
separate from combat circulation and the bulkhead bypass.

## Validation limits

The generator checks standing positions at all playable heights, one-block movement clearance, floor and stair access
to rooms and fighter positions, stair width and headroom, and both control bypasses while the hazards are active. At
least 23,000 standing positions must be reachable by ordinary floors and stairs. It also checks interaction reach and
support, board visibility, capture positions, cover and peek rays, the course's landings, landing cylinders to the sky,
headquarters vehicle approaches, environment emitters, the crane's swept volume, the world border and ship clearance.

Circulation checks treat partial solid blocks as full blocks, and buttons and levers as passable. The generator does not
simulate player movement, jump timing, bot navigation, rendered textures or round events, and the prop checks use
bounding boxes rather than the model meshes. Those need a real client.
