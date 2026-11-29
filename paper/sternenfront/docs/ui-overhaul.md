# Sternenfront UI overhaul

A proposal with a working prototype. [ui-overhaul.html](ui-overhaul.html) shows every screen, composed from the pack's
textures. Nothing here was seen in a client: the build and the unit tests pass, and the rest needs a round in game.

## The rule behind it

The lobby decides what concerns the round. The deploy screen decides whom you fight as. Each hotbar item has one
purpose, and a vote never shares a menu with a personal choice.

## The flow before, and where it loses players

1. **Join.** The hotbar shows `Fraktion wählen`, `Klasse & Bot-Stärke`, `Abstimmung`, the stats head and the hub item.
   - The second item mixes a personal choice (class) with a group vote (bot difficulty).
   - The bot vote sits behind a small cog in the class menu's toolbar. A player who finds it sees three options right
     after choosing a side, with nothing saying that it is a vote or whom it affects.
   - `Abstimmung` does not say what is voted on.
2. **Class menu in the lobby.** A player without a faction sees the roles of the side they would probably get. The names
   differ per side (`Klonsoldat`, `B1-Kampfdroide`), so the choice is made before the player knows what it means, and
   30 seconds or more before it takes effect.
3. **Round start.** The intro plays and everyone lands at headquarters as the lobby's class. Nobody sees the deploy
   screen yet.
4. **First death.** After the kill cam the deploy screen opens for the first time, with a five-second wait and a
   fifteen-second timer already running. The player meets class cards, elite and hero cards, a map, a button and two
   countdowns at once, under time pressure.
5. **Every later death.** A player who does not understand the screen and clicks nothing stays out for fifteen seconds,
   three times the wait. Confusion is punished with the longest respawn.

## The new flow

1. **Join.** Chat names the goal and says that the unit is chosen at deployment. The hotbar has five purposes in three
   groups (see below).
2. **Faction.** Unchanged menu, with one new line: the choice is the player's own, and without one they are assigned.
3. **Vote.** One item, `Abstimmung · Bots und Map`, opens one screen: the bots' strength on top, the maps below. Every
   bot option says `Gilt für die Bots beider Fraktionen.` The sidebar shows what the bot vote stands at.
4. **Round start.** After the intro everyone hovers above the map with the deploy screen open. There is no wait. The
   class the player last landed as is marked. The player picks a class card and clicks the yellow button, and their
   side's craft sets them down at headquarters. After 20 seconds the timer deploys whoever has not clicked. `Los!` and
   the opening chat lines come when the player lands.
5. **Death.** Kill cam, then the same screen. Doing nothing is now the fastest safe way back: after 8 seconds the timer
   deploys the player at the recommended spawn as their class. Clicking a spawn deploys there as soon as the
   five-second wait is over. Clicking a class, elite or hero card moves the timer to 20 seconds after the death, so
   changing the unit never costs the time to pick a spawn.
6. **Late joiners** of a running round get the same first deploy screen instead of being dropped at headquarters.

## Waiting-lobby hotbar

```
 slot   1            2              3    4    5          6             7    8          9
       [Fraktion]   [Abstimmung]    .    .   [Stats]    [Einheiten]    .   [Start]    [Lobby]
        your own     vote                     about you  to read up        staff      leave
```

| Slot | Name when held | Opens | Shown when |
|---|---|---|---|
| 1 | `Fraktion wählen · deine Seite` | faction menu | always |
| 2 | `Abstimmung · Bots und Map` | vote screen | bots are on or there are several maps |
| 5 | `Stats` | stats menu | always |
| 6 | `Einheiten ansehen` | unit viewer | always |
| 8 | `Spiel starten` | `/start` | staff |
| 9 | `Zur Lobby` | hub | always |

The class item is gone. Slot 6 is new in the shared `LobbyHotbar` as an optional guide, so other games are unchanged.

## Menus

### Faction (`Clone Wars · Fraktion`)

The existing two cards and their art. New last lines in each tooltip: `Gilt nur für dich. Ohne Wahl wirst du zugeteilt.`

### Vote (`Clone Wars · Abstimmung`)

One screen in the pack's card style, `VoteScreen`, with two shelves of three large cards.

```
 row 1  [X Schließen]   STÄRKE DER BOTS
 row 2  [ ^  Leicht  ] [ ^^ Normal  ] [ ^^^ Veteran ]
 row 3  [ 0 STIMMEN  ] [ VORN: 2    ] [ 1 STIMME    ]
 row 4  MAP ------------------------------------------
 row 5  [ ?  Zufall  ] [ Tessar     ] [ Sturmwerft  ]
 row 6  [ 0 STIMMEN  ] [ 1 STIMME   ] [ VORN: 2     ]
```

- Each card shows its picture, its votes and its name. Chevrons rank the bots; each map has a scene of its own (the
  wreck in the dunes, the shipyard in the storm), and a map without art gets a planet.
- The leading cards' votes are gold and read `VORN: n`. The viewer's own card has the white frame the deploy screen
  uses. Before the first vote the configured strength reads `STANDARD`. Once the map vote closes its card reads
  `STEHT FEST`.
- The votes are drawn by the chest's title, which is fixed while the chest is open, so a vote opens the screen anew for
  everyone looking at it.
- `vote.maps` in `config.yml` names each map's card and the item a client without the pack sees. Four map options
  (chance and three maps) take the wide cards, two to a row, with the name and the votes beside the picture. More than
  four fall back to plain items on the lower shelf.
- The item keeps the ballot icon, `MenuIcon.VOTE`. With one vote item nothing shares it any more, and a new hotbar
  icon would need `packOverrides` with a client jar.

### Unit viewer (`Clone Wars · Einheiten`)

The former class menu, without the bot cog and with nothing to decide.

```
 row 1  [X Schließen]   [Banner: Galaktische Republik]   .
 row 2  [Soldat              ]   [Schwer               ]
 row 3  [Aufklärer           ]   [Sanitäter            ]
 row 4  [W]  EE-3-BLASTERKARABINER / WAFFE · KLICK WECHSELT SIE
 row 5  [F]  THERMALDETONATOR / TASTE F   |  GESUNDHEIT 10   TEMPO 100 %
 row 6  [Q]  ADRENALIN / TASTE Q          |  SCHADEN 2       REICHWEITE 90 M
```

- Banner tooltip: `Deine Fraktion. So kämpfen ihre Einheiten.` / `Deine Einheit wählst du beim Einsatz.`
- The shown card wears the white frame of the vote and the deploy screen. A card says `▸ Ansehen`, the shown one
  `✔ Angezeigt`.
- The chest's title writes the read-out in the deploy screen's letters and symbols, so a click on a card opens the menu
  anew. The action bar says `Für deinen ersten Einsatz vorgemerkt: Klonsanitäter`, and the first deploy screen opens
  with that card marked. The player can still take any other there.

### Deploy screen (`Clone Wars · Einsatz`)

The same window as before, now also the first thing a player sees in a round.

```
 chest  row 1   .  .  .  .  .  .  .  .  [X]
        row 2  [Soldat            ] [Schwer            ]
        row 3  [                  ] [                  ]
        row 4  [Aufklärer         ] [Sanitäter         ]
        row 5  [                  ] [                  ]
        row 6  [Elite   ] [Held 1 ] [Held 2 ]
 own    row 1   .  A  .  .  .  .  C  .  .        the map: north up, HQ, posts A to E
        row 2  HQ  .  .  B  .  .  .  .  .
        row 3   .  .  .  .  D  .  .  E  [Landung]
 hotbar        [      Jetzt einsetzen · auto in 20 s      ]
 line under it  Oben Einheit wählen · unten Ort anklicken
```

- The line under the map now names both steps in order. It used to describe only the spawn click.
- The button's tooltip says `Ohne Klick startest du automatisch mit deiner kostenlosen Klasse.`
- First deployment: no wait, button reads `Jetzt einsetzen · auto in 20 s`, only headquarters is open.
- After a death: `Einsetzen in 3 s` during the wait, then `Jetzt einsetzen · auto in 3 s`.

## When class choice happens

On the deploy screen, at the first deployment and after every death. The lobby only shows the units. Every round
starts with the class the player last landed as marked, or the role last looked at in the viewer, so a player who keeps
their class needs one click on the yellow button.

## Tunables (`config.yml`, `respawn`)

| Key | Value | Meaning |
|---|---|---|
| `seconds` | 5 | wait after a death, unchanged |
| `auto-seconds` | 8, was 15 | untouched screen deploys this long after the death |
| `planning-seconds` | 20, new | deadline after the death once a unit card was clicked |
| `first-seconds` | 20, new | timer of the first deployment, which has no wait |

## What the prototype implements

- Lobby hotbar as above and the guide slot in `LobbyHotbar`.
- Sidebar: faction (`Wird zugeteilt` without one) and the bot vote's standing. The class line is gone.
- Unit viewer instead of the class menu.
- First deployment and late joins through the deploy screen.
- Faster automatic redeployment and planning time after a card click, with one test beside the existing ones.
- The hint line and tooltips above.

## Since the first prototype

- One vote screen with its own card art instead of two plain lists.
- The class a player last landed as is kept in `bc_player_settings` (`sternenfront-class`) and marked on the next
  round's first deploy screen. The unit viewer still marks the role looked at last for this round.
- The deploy window has numbered badges for its two steps, `1 Einheit wählen` over the cards and `2 Einsatzort` over
  the map. The second badge stands at the right of its strip because the client prints its own inventory label at the
  left, which would show on a badge there.
- `Los!`, the controls line and the music credit reach each player at their first landing, late joiners included. The
  team lists and the bots' strength are still announced when the battle begins, since they concern the round.
- The unused `STERNENFRONT_CLASS_WITH_BOTS` overlay is gone from `UiFont` and the pack.

## After the first UX review

An independent review of the [screenshots](screens/README.md) asked for changes on every screen. What changed in the
design, beyond wording:

- The deploy screen's headings describe (`Deine Einheit`, `Dein Einsatzort`) and no longer number the views, since the
  numbers made two optional choices read as steps. This replaces decision 4 below.
- The deploy button names an action and its spawn. The countdown left it for a status line above it, under a line that
  names unit, spawn and cost together. The card for the other view lost a row of height to make room.
- One wording and one number for the wait wherever it shows, from `Deployment.status` and `Deployment.countdown`.
- A refused click says what to do instead. The map's instruction moved beside the map.
- The lobby hotbar's names are prompts, `Rechtsklick · …`, written by the shared `LobbyHotbar` for every game.
- The vote screen states each shelf's rule and the viewer's vote in words, and every card counts its votes.
- The landing's controls stay in chat, in lines short enough to miss the weapon's name and the heat meter.

The diagrams above show the screens as first built. [screens](screens/README.md) has them as they are.

## Left for later

- **A look in a client** is done: [screens](screens/README.md) has every screen from the verify rig.
- **Fade into the first deploy screen.** The intro ends on a black frame and the screen appears in a hard cut. That
  transition belongs to the landing and intro work.
- **The proxy must be redeployed with the plugin.** `PlayerSetting` gained a constant, and a proxy with the older
  list rejects the message that reports the choice.

## Considered and rejected

- **Two vote items, one per vote.** The first prototype had them. One screen shows both at a glance and frees a slot.
- **No deploy screen after a death unless the player asks for it** (redeploy at the recommended spawn, right click to
  plan). It would hide the confusing screen for most deaths. It also hides the spawn map, the heroes and the elites,
  and with the kill cam only 2.5 seconds remain to ask for the screen. The shorter timer gets most of the benefit.
- **Deploying exactly when the wait ends if nothing was clicked.** The screen would show for 2.5 seconds and vanish,
  which is a new confusion.
- **Removing the unit viewer and explaining the game in a book.** The viewer exists, has its art, and gives the waiting
  time something to do. A book would be text only.
- **Class choice during the intro.** The intro is a camera scene and a chest menu would cover it.
- **Keeping the class item in the lobby under a clearer name.** It keeps the early, blind choice that the first deploy
  screen makes unnecessary.

## Decided

1. 8 seconds until an untouched screen redeploys, 20 once a unit card is clicked, 20 for the first deployment.
2. The unit viewer marks the role looked at last for the first deploy screen.
3. One combined vote screen.
4. The deploy screen has step headings. Replaced after the first UX review: the headings stay, their numbers went.
