# Imported furniture

Three supplied scenes became 52 Nexo furniture items: 30 market props, 21 Halloween props and one quest board.
The item IDs and German names are in [blockcraft_imported.yml](items/blockcraft_imported.yml).

## Use the furniture

Stage the Nexo jar as in the [furniture setup](README.md#stage-the-licensed-plugin). The network pack includes the
models, and `stageNexo` includes their definitions and textures. No MythicMobs or client mod is needed.

As an operator, give yourself a prop:

```text
/nexo give blockcraft_market_market_stall 1 <player>
/nexo give blockcraft_halloween_ghost 1 <player>
/nexo give blockcraft_quest_board 1 <player>
```

Place it with right click. Furniture has four rotation directions, and every prop has a targeting hitbox.
The tables, the covered stall, and the Halloween fences, grave markers, cauldrons, pumpkins and street-lamp bases are
solid. Leaves, candle flames and hanging parts stay passable. The other props have only their interaction hitbox.

The six chest, crate and cart items open persistent three-row storage. Lanterns and candle-bearing props emit
level-12 light. The ghost and scarecrow are decorations with no AI. On the lobby server, the quest board shows the
configured quests and their progress in chat. A finished quest's button pays the reward the same way its quest
giver does.

Do not put valuables in storage placed as scenery, because map saves and seasonal refreshes remove and recreate
scenery. The lobby also restores its world template on startup, so only storage contents saved by `/map save`
survive. Use a persistent world for player storage.

## Lobby placement

The lobby layout is in `worlds/lobby/blockcraft/scenery/furniture.yml`. Its 15 Halloween placements appear from
October 17 to 31. `/event halloween` forces that occasion across the network, and `/event auto` restores the calendar.
`items/blockcraft_interior.yml` adds a half-size candle that reuses the imported candle model.

## Edit and validate

The converted models, textures and rigs in the resource pack are the source. Edit them directly, keep their
per-material UVs, and keep `resourcepack/catalogs/furniture.json` in line with the Nexo IDs. Nexo's display scale
restores each object's size, and its half-block translation cancels the placement offset.

```sh
./gradlew :resourcepack:verifyAssets :resourcepack:pack
uv run --project resourcepack --locked python resourcepack/test_imported_props.py
```

The first command validates and packages the assets. The second checks the textures of several props for opaque
regions.
