# Resource pack

How the proxy serves the pack is in the [root README](../README.md#resource-pack). This file is for changing what it draws.

The [pack layers](SPLIT_PACK.md) describe the archives, client stack order, and rollout. The
[presentation test guide](../paper/api/PRESENTATION.md) covers screen effects, gameplay accents, and the Sternenfront
intro.

## Edit and validate assets

Finished imports are authoritative Minecraft files. Edit their models and textures in `src/assets`, their rigs in
`bettermodel`, and their furniture rules in `../nexo/items`. `catalogs` records their native item and rig identifiers.
The weapons in `finished-weapons.txt` and their pose models are preserved when authored equipment is regenerated.

Render a finished native model without its original import file:

```sh
uv run --locked python assets.py preview blockcraft:item/props/imported/halloween_candle
```

`--yaw 217` shows the rear. The preview uses the first animation frame and does not draw vanilla textures, which are
not bundled.

For an authored family, use the locked Python environment from this directory:

```sh
uv run --locked python assets.py list
uv run --locked python assets.py generate planet
```

The second command prints an isolated output directory under `build/assets`. It leaves accepted source files unchanged.
Inspect its `asset-report.json` and previews, then apply that exact result:

```sh
uv run --locked python assets.py apply /absolute/path/to/generated-workspace
uv run --locked python assets.py check
```

Applying revalidates the result and rejects changed source inputs, modified generated files and concurrent edits. It
copies only changed accepted files. `--apply` generates and applies in one step, and `--output` picks a new scratch
directory.

The Gradle family tasks use the same workflow. `:resourcepack:regenerate` processes all authored visual families in
dependency order; sounds need an explicit family. `./gradlew build` validates and packages accepted assets without
regenerating art. `stagePlugins` stages the packs, rigs, and plugin configuration. A new backend `PackModel` needs
`:paper:api:packOverrides -PclientJar=/absolute/path/to/the/matching/client.jar`.

`AssetFiles.py` exports shared models, `NativeArt.py` builds cuboids and renders them in software, and `KitPixels.py`
paints material tiles. `ModelSurfaces.py` clips hidden and competing face patches without moving their texture
coordinates. BetterModel draws each bone as its own item display, so two cubes' faces in one plane flicker as a rig
moves; `test_rig_surfaces.py` fails on such faces in a Zombies rig, and the generators keep faces of different bones a
tenth of a pixel apart. Software previews cannot show translucency, item framing or collision, so those need a real
client. [AGENTS.md](AGENTS.md) gives the completion rules.

## Constraints from the client

- **Plain fallback.** Shared code draws a vanilla version for a client without the pack, because a client can be in the
  world before it loads. `UiFont.overlaid` has no fallback, and Sternenfront's class menu uses it. A menu's own `screen()` falls back to its plain title.
- **Slot highlight.** The pack blanks `container/slot_highlight_back` and `_front`, because the highlight would mark one
  square of a card or toolbar button. The client has no per-screen switch, so this holds in every inventory. A menu
  item that needs a frame draws it in its own model, as Sternenfront's spawn markers do with `oversized_in_gui` so the
  frame can cover the slot's border.
- **Scope.** `HudArt` draws the long rifle's reticle into `textures/misc/long_rifle_scope.png`, which a helmet shows as
  its camera overlay. The client stretches an overlay over the whole screen, so the reticle is drawn for 16:9 and is
  slightly oval on other screens.
- **Boss bars.** `HudArt` blanks the `pink_*` and `notched_20_*` boss bar sprites, because Sternenfront's objective
  line and minimap carry only text on a boss bar line. The client has no per-server switch, so on every server of the
  network a pink bar or one with twenty notches shows its text and no bar. Any other plugin's boss bar needs another
  colour and overlay.
- **Items other players can see.** A held or worn item or a display keeps its vanilla item and asks for the pack's model
  through custom_model_data. The pack overrides the vanilla item in `assets/minecraft/items/<item>.json` with a `select`
  on that string, whose fallback is the item's own vanilla definition. So a client without the pack draws the vanilla
  item. `item_model` set for one viewer is only for menus, which nobody else sees.
- **Title lettering.** `<display>` is only for titles, because `Notifications` turns it into bold text for a client
  without the pack. At title scale about thirteen letters fit a 1366x768 screen.
- **Counted text.** A player's own pack may replace `minecraft:font/ascii.png` or the default font with letters of other
  widths, and only the client knows them. Text whose width the server counts, such as the deploy screen's lines and
  the action bar beside the ability tiles, draws from `text.png`, the pack's copy of the vanilla sheet, in
  `blockcraft:text` or a deploy line font. `PackArt` writes the letters' advances to
  `paper/api/src/main/resources/text-glyphs.properties`, which `UiFont.width` counts with.
- **Wide glyphs.** The client packs font glyphs into atlases 256 pixels across and draws a glyph wider than that as a
  missing-glyph box. `StoryArt` therefore draws the story dialogue's 300-pixel panel as left and right halves.
- **Crosshair marks.** The client centres a subtitle by the advances it measures from each glyph's last inked column, and
  draws a font pixel there two GUI pixels wide. `HudArt` therefore draws the marks, arcs, spread ticks and readiness
  marks at twice the resolution, centred between the middle texels, with a nearly clear texel in each cell's last
  column; `UiFontTest` checks that each still takes no room. The hit marks (`HitMarker`: hit, headshot and kill at
  `U+E23A` to `U+E23C`, then weak point, break and riposte at `U+E23D` to `U+E23F`) live in the base pack, since
  Zombies draws them too; the arcs, spread ticks and readiness marks stay with Sternenfront. Zombies draws them at half
  size (`HitMarker.Size.HALF`, `U+E270` to `U+E275` from `crosshair_marks_half.png`), four texels to a font pixel, so
  one pixel of the art fills one GUI pixel and must sit on the GUI's pixel grid. The title's origin is a corner of the
  crosshair's middle pixel, its lower right on an even GUI size and its upper left on an odd one, which the server
  cannot know. `HudArt` therefore draws the half-size marks pixel by pixel round the corner where each cell's middle
  columns and rows meet, mirrored across it, so they sit half a GUI pixel off the crosshair's middle on any GUI size,
  as the full marks do; `UiFontTest` checks the mirror. A subtitle's line lies 5 font pixels below the origin and the
  client draws a glyph's top 7 minus its ascent below the line, so the 16-pixel art needs an ascent of 20; the client
  rejects an ascent above a glyph's height, so the half-size cells are 80 texels tall, 20 font pixels, with the art at
  the top. Each advances 17, which `UiFont.centredBehindHalf` expects.
- **Sounds.** World sounds must be mono, because the client places only mono sounds in the world. Each script replaces
  only its own entries in `sounds.json`.
- **Portraits.** `SternenfrontArt.java` renders the role cards into `resourcepack/art/sternenfront` from the class
  models. `generateTextures` runs that generator before `PackArt` copies them into the menu tiles.

## Making a model

Authored Sternenfront equipment and body models come from `SternenfrontArt.java`.

The hand-made 3D models live in `assets/blockcraft/models/item/<set>/`, each named by its `PackModel`. They are cuboids
textured with vanilla block textures, which keeps the pack small and the look vanilla. Made in Blockbench, a model is
exported with "Java Block/Item".

- Elements must stay between -16 and 32 on every axis, so a larger set piece is scaled up by its display.
- Textures stay at 16 to 64 pixels, because every change makes every client download the whole pack again.
- A model that needs its own texture puts it under `textures/item/<set>/`, or under `textures/block/<set>/` when it also
  draws vanilla block textures, because a model draws from one atlas.
- A held model points along +z and borrows the Zombies guns' display transforms. Their `fixed` transform turns them
  side-on into the plane where a vanilla item sprite lies on an item display, so a display shows the same profile with or
  without the pack.
- A hat stands on the head's 0..16 cube and is worn on an item that is neither armour nor a skull, because the client
  draws a worn skull as a skull whatever its model.
- A tinted `PackModel` takes the colour of its `tintindex: 0` faces from the item's first custom_model_data colour, so
  one model draws every blade colour.
- The client sorts each face by the alpha of its own texture region: a face with partial alpha draws in the sorted
  translucent pass and the rest of the model stays solid. A lightsaber's white core is opaque and its two tinted
  shells fade across each face, which is as close to a glow as an item model gets without additive blending.
- Item icons use a native 16-pixel grid, transparent margins and upper-left lighting. HUD symbols use seven pixels of ink
  in each eight-pixel tile to align with the text baseline.

## TTT 2 chore games

`ChoreArt.java` draws each chore game as its station: a screen as large as the chest screen, the only glyph of the font
`blockcraft:chore/<game>`, and the pieces that move on it as `items/chore/<game>/<part>.json`. `ChoreGame` shows the
screen as its `screen()` and builds every moving part with `piece(fallback, part)`, which `MenuIcon.picture` marks, so a
client without the pack sees the fallback item on the plain panel. A new game adds a `Game` to `ChoreArt` with slots
that match its layout in `paper/ttt/.../task/game`. The `chores` family (`:resourcepack:generateChoreArt`) regenerates
only these assets and a contact sheet in the workspace's `build/previews/chores.png`, which lays each screen out in a
sample state above all its parts.

## Sternenfront first-person weapons

`SternenfrontArt.java` assigns each gun a `GunPose` family, which supplies resting transforms, a firing kick, a lowered
sprint pose and an aim pose for both hands. The aim pose puts the gun's sight half a block ahead of the eye and just
below it, so the barrel runs to the crosshair; a pair of pistols sits either side of it. The vanilla item
override draws `<model>_aim` only in the first-person hands, while the client's own use key (right click) is down.
A long rifle's aim models draw nothing, because the scope's reticle covers the view while it aims. Vanilla mirrors the
left hand's X translation, yaw and roll, so the authored hand transforms are identical.

`:resourcepack:generateBattle` regenerates the equipment, firing, lowered and aim models. Java writes the transforms to
`build/sternenfront/gun-poses.json`, which `BattleArt.py` reads, so running `BattleArt.py` directly needs a fresh Java
generation first. `verify_weapon_poses.py`, run by `assets.py check`, checks the poses against what `PackModel`
registers.

The firing and lowered states are discrete model swaps. Twin-pistol models are one gun per equipped hand. Client checks
must cover both dominant-hand settings, offhand pairs, firing, lowered and resting at normal and wide FOV, and the B2
wrist cuff's overlap with the vanilla hand.

## Objective model prototypes

`ObjectiveArt.py` generates the shield generator, power relay, and communications console with active, damaged,
and disabled states, as nine item routes under `sternenfront/objectives` in the Star Wars archive.
`:resourcepack:generateObjectiveArt` regenerates them and writes a manifest, software renders and operator instructions
(`README.md`) to `build/previews/objectives` in the scratch workspace.

The generated `nexo/items/blockcraft_starwars_objectives.yml` gives each a one-block solid core in every state, which
`FurnitureSolids` mirrors into world blocks. Raw item displays are not solid, so place the props through Nexo or the
furniture layout. Sternenfront's [field objectives](../paper/sternenfront/README.md#field-objectives) connect them to
map circuits.

## Planet building kit

`PlanetKitArt.py` generates Kamino and desert modules (`:resourcepack:generatePlanetKitArt`). The
[builder guide](art/planet-kit/README.md) records the snap grid, openings, connectors, support requirements and
assembled examples. Nexo definitions are in `nexo/items/blockcraft_starwars_planet_kit.yml`, and Nexo placements get
structural backing and collision through `FurnitureSolids`.

`MilitaryKitArt.py` adds shared military pieces and surface variants. `KitActors.py` adds static actors and
BetterModel rigs. Their Gradle tasks are `generateMilitaryKitArt` and `generateKitActors`; both belong to
`regenerate`. The [shared kit guide](art/shared-kit/README.md) covers the sliding door and collision cores.
The [actor guide](art/kit_actors/README.md) covers bone routes, clips and static or animated placement.
All three kits belong to the Star Wars pack, which the ordinary lobby does not load. Packaging them does not deliver
them; the proxy's `resource-pack.groups` decides which servers get the pack.

## Exemplar 7

`ExemplarArt.py` authors Zombies' boss rig `zombies_exemplar7` from cubes, writes its bone meshes with `RigExport` and
renders its key poses to `build/previews/exemplar`. Its family is `exemplar` (`:resourcepack:generateExemplarArt`).
Zombies times damage and hitboxes to the clip moments in `MOMENTS`, so generation fails when one of them is not a
keyframe or sinks more than 0.3 blocks into the floor, or when the creature outgrows its sizes or a doorway 7 blocks
wide and 8 tall in any clip. The core's cubes set `light_emission`, which the software previews do not show.

## Sturmwerft shipyard props

`YardArt.java` authors nine props with their own 64-pixel atlases in `models/item/sternenfront/yard/` and
`textures/item/sternenfront/yard/`, using no vanilla textures. `:resourcepack:generateYardArt` regenerates them and a
contact sheet at `build/previews/yard.png` in the scratch workspace.

The `PackModel` paths are `console`, `power_coupler`, `engine_cradle`, `cargo_stack`, `repair_droid`, `wall_panel`,
`clone_tank`, `embryo_rack` and `gene_archive`, all under `sternenfront/yard/`. They use `ItemDisplayTransform.NONE`
with no model display transforms. The ground origin is `(8,8,8)` and the front points along +Z. The runtime cancels the
client's extra half-turn, as it does for dropships, so do not add another corrective rotation.

Every element corner, rotated corners included, fits `x,z = -8..24` and `y = 8..32`: at scale 1 a prop fits two blocks
across and rises at most 1.5 blocks above the display position. `YardArt` checks these bounds, the tighter bounds of the
three cloning props, and the explicit UVs before writing each model. The cloning props' atlases use only alpha 0 and
255, and each capsule window is a single face. [STURMWERFT.md](../dev/mapgen/STURMWERFT.md) lists the placements.

## Presentation assets

`PresentationArt.java` generates the named post-processing chains. Run `:resourcepack:generatePresentation` to
regenerate only those assets.

The item and text shader overrides preserve Minecraft 26.3's ordinary rendering branches. Exact color markers opt
into effects. Item markers use RGB `(233, mode, 197)`, where modes 1, 2, and 3 select hologram, plasma, and pulse.
Each affected model face needs `tintindex: 0`, and each element needs `shade: false` to preserve the marker bytes.
`VisualEffects.MaterialEffect` supplies that color through the first custom-model-data color.

Text markers use RGB `(231, mode, 197)` and select float, shake, brightness pulse, rainbow, or shine. Marked text
shadows are suppressed. No plugin writes them, but the colours stay reserved.

GUI text can also be a HUD panel, which the text shader moves into a corner of the screen and colours from its tint
table. The table at the top of `hud_panel.glsl` lists every colour the text shader reserves, for panels and text effects
alike; ordinary text must avoid them and their darkened shadows. `HudPanelTest` checks that the api's `HudPanel` writes
the same corners and tints in the same order.

- A panel takes no width and starts in its line's middle, where the shader expects it.
- The shader finds a glyph's boss bar line from where the glyph lies in it, so every glyph of `HudArt`'s
  `blockcraft:minimap` font hangs from the line's top and is at most 16 pixels tall (`MinimapLayoutTest`).
- The minimap uses the top-left corner and the kill feed the top-right, both on the minimap's boss bar line.
- Sternenfront's ability tiles use the bottom-right corner with the `blockcraft:abilities` font, placed at the middle of
  the action bar. That corner lies `HudPanel.BOTTOM_RIGHT_HEIGHT` above the screen's bottom, a column of four tiles.
  Their art has twice the texels of its GUI size, and `HudArt` writes every icon to `build/hud/ability-icons.png`.
- The story dialogue panel uses the bottom-centre space, which ends `HudPanel.BOTTOM_CENTRE_BOTTOM` above the screen's
  bottom, just over the hearts.
- Zombies' weapon panel uses the bottom-right corner with the base pack's `blockcraft:zombies/weapon` font.
  `BOTTOM_RIGHT_DOUBLED` draws it twice as large where the doubled panel clears the hotbar and takes at most 15% of
  the GUI's width, on a GUI at least 854 wide: a 16:9 screen up to GUI scale 2 at 1080 rows and up to scale 3 at 1440,
  never at its automatic scale. `HudArt` draws each gun's icon from its pack model, so
  a changed gun model needs `assets.py generate hud`.
- Zombies' station screens come from `StationArt` (family `stations`), a chest screen per layout with a line font for
  each height a card writes at. `StationScreen` lays the cards out from the same numbers, which `StationScreenTest`
  compares.

Sternenfront target outlines reserve scoreboard colors `DARK_AQUA` and `DARK_RED`. Its server sends those colors only
to combat viewers with the pack applied. The outline shader stores logarithmic reversed-Z depth in the RGB bytes and
uses alpha bytes 1 and 2 to identify the factions. The post-effect compares each silhouette pixel with the main scene's
depth, including the neighboring pixel receiving the outline. Covered pixels stay clear, and other glow colors retain
Minecraft's original outline and blur. Do not use the reserved colors for ordinary glowing entities.
The native outline buffer has no depth attachment. Exactly overlapping outlined front surfaces can suppress an
edge when a later surface overwrites its depth. The comparison stays conservative rather than exposing covered pixels.

`ScreenEffects` uses Paper 26.3's named post-effects API. Cinematic fades have 33 levels, with optional letterbox bars.
Atmospheric presets change screen color and distortion. They do not add world lighting, weather simulation, or video
playback. Cleanup removes only Blockcraft's presentation post-effects and preserves other namespaces.
Gameplay accents use eight intensity levels under `presentation/accent`. `VisualEffects.accent` controls their
duration, fade, and cooldown without suspending normal HUD updates. It clears them when a cinematic starts.

`verify_shaders.py --client <26.3-client.jar> --glslang <validator>` compiles the core variants and post-effect pairs.
It needs Python 3 and glslangValidator. It does not download dependencies or change the pack. A new Minecraft version
needs validation against that version's vanilla shaders and a real client rendering check.

`verify_target_outlines.py --client <26.3-client.jar>` renders the actual outline shaders with ModernGL, EGL, and
OpenGL 4.5. It checks full and partial cover, thin cover at up to 256 blocks, edge clipping, a rotated cube, and preservation
of ordinary vanilla glow. The fixture uses Minecraft's reversed-Z range from zero to one. Software Mesa can run it on a
machine without a display. These fixtures do not replace a check with the player's client or shader mod.
