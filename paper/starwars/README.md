# Star Wars models

`StarWarsModels` provides five creatures and nine weapons. The creatures are `acklay`, `rancor`, `nexu`, `reek`, and
`nexu_cub`, a smaller, different Nexu model. The weapons are `ca87`, `dl44`, `e11`, `ee3`, `ee4`, `amban`, `nn14`,
`rocket`, and `thermal`. Production loads the plugin in Sternenfront, with practice and scenery exhibits off by default.

## Use the models

Install `StarWarsModels`, BlockcraftAPI, LuckPerms, and BetterModel 3.6.0 on Paper 26.3.
Stage the five `resourcepack/bettermodel/sw_*.bbmodel` files in `BetterModel/models` and distribute the network resource pack.
Nexo is optional. It provides placeable display versions through `nexo/items/blockcraft_starwars.yml`.

An operator can use these commands:

```text
/arsenal give e11
/arsenal spawn nexu
/arsenal clear
```

`give` uses the fifth hotbar slot and refuses to replace an unrelated item.
Right click fires. Sneaking reduces spread. Heat and cooldowns limit firing.
The CA-87 fires eight pellets. The EE-3 fires a three-shot burst. Rockets travel before impact, and thermal detonators
bounce before their fuse expires. Explosions damage imported creatures without changing blocks or damaging players.
The practice weapons target only creatures this plugin created. Sternenfront uses the EE-3, DL-44 and thermal detonator
models with its own combat code; the practice firing code does not run its loadouts.

Spawned creatures use Husk pursuit and melee AI with their configured health, damage, and speed.
BetterModel supplies their animation clips and hitboxes. They drop no zombie loot.
World protections still control damage, so the lobby cannot serve as a hostile combat arena.
The creatures are removed when the plugin stops.

## Configure a practice gallery

Set `practice.enabled`, its world and bounds, and an `exhibits` list in the plugin's `config.yml`.
Each exhibit specifies `kind`, `x`, `y`, and `z`, inside the practice area.
Exhibits are stationary animated targets with separate practice health that resets after defeat.

Inside that area, visitors can run `/arsenal test <weapon>` or right-click a weapon's Nexo display to borrow it.
Besides the nine weapons, `/arsenal test` lends `a280`, `e11d`, and `dc17m`.
Loans cannot be dropped or stored and are removed on exit or logout. They only score hits against practice targets.
The ordinary furniture gallery and lobby protections remain active.

## Configure passive kit actors

Stage `resourcepack/bettermodel/kit_*.bbmodel` in `BetterModel/models`. Keep the generated
`assets/bettermodel/items/model/kit_*.json` routes after merging BetterModel's pack.

Set `scenery.world` and add entries to `scenery.exhibits` in `config.yml`:

```yaml
scenery:
  world: world
  exhibits:
    - kind: astromech
      x: 0.5
      y: 64
      z: 0.5
      yaw: 180
      animation: idle
```

Kinds are `astromech`, `gonk`, `mouse`, `bantha`, `dewback` and `womp_rat`. Animation is `idle` or `walk`.
These are stationary, invulnerable carriers without AI, damage hitboxes, movement collision or riding.
Their chunks stay loaded until the plugin stops, and the plugin recreates them from configuration.

## Edit and validate the assets

The creatures and blasters are native Minecraft models, textures and BetterModel rigs, edited directly.
Their identifiers and bone names are in `resourcepack/catalogs/starwars.json`. Preserve the bone item routes when
importing another BetterModel export.

```sh
./gradlew :resourcepack:verifyAssets :resourcepack:pack
```

`:resourcepack:generateRigModels` regenerates the authored bodies and their rigs. It preserves the native weapons in
`resourcepack/finished-weapons.txt` and their pose variants. For a preview before applying, run
`uv run --locked python assets.py generate rigs` from `resourcepack`. The
[asset workflow](../../resourcepack/README.md#edit-and-validate-assets) describes review and application.

Hostile AI and projectile behaviour have not been checked in a client.
