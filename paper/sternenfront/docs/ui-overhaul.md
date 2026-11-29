# Sternenfront UI overhaul

A proposal with a working prototype on `feat/sternenfront-ui-overhaul`. Nothing here was seen in a client: the build and
the unit tests pass, and the rest needs a round in game.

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
3. **Votes.** Two items of the same look, each named for what it decides: `Abstimmung · Stärke der Bots` and
   `Abstimmung · Map`. Every bot option says `Gilt für die Bots beider Fraktionen.` The sidebar shows what the bot vote
   stands at.
4. **Round start.** After the intro everyone hovers above the map with the deploy screen open. There is no wait. The
   player picks a class card and clicks the yellow button, and their side's craft sets them down at headquarters. After
   20 seconds the timer deploys whoever has not clicked.
5. **Death.** Kill cam, then the same screen. Doing nothing is now the fastest safe way back: after 8 seconds the timer
   deploys the player at the recommended spawn as their class. Clicking a spawn deploys there as soon as the
   five-second wait is over. Clicking a class, elite or hero card moves the timer to 20 seconds after the death, so
   changing the unit never costs the time to pick a spawn.
6. **Late joiners** of a running round get the same first deploy screen instead of being dropped at headquarters.

## Waiting-lobby hotbar

```
 slot   1            2                  3               4    5          6             7    8          9
       [Fraktion]   [Abst. Bots]       [Abst. Map]      .   [Stats]    [Einheiten]    .   [Start]    [Lobby]
        your own     vote               vote                 about you  to read up        staff      leave
```

| Slot | Name when held | Opens | Shown when |
|---|---|---|---|
| 1 | `Fraktion wählen · deine Seite` | faction menu | always |
| 2 | `Abstimmung · Stärke der Bots` | bot vote | bots are on |
| 3 | `Abstimmung · Map` | map vote | several maps, vote still open |
| 5 | `Stats` | stats menu | always |
| 6 | `Einheiten ansehen` | unit viewer | always |
| 8 | `Spiel starten` | `/start` | staff |
| 9 | `Zur Lobby` | hub | always |

The class item is gone. Slot 6 is new in the shared `LobbyHotbar` as an optional guide, so other games are unchanged.

## Menus

### Faction (`Clone Wars · Fraktion`)

The existing two cards. New last lines in each tooltip:

```
Galaktische Republik
Klonsoldaten und Jedi verteidigen
die Galaktische Republik.

2/8 Spieler
· Thomas
· Mara

Gilt nur für dich. Ohne Wahl wirst du zugeteilt.
▸ Beitreten
```

### Bot vote (`Clone Wars · Abstimmung: Stärke der Bots`)

The shared `VoteMenu`, reached from its own item and closed from its corner. It no longer leads back to the class menu.

```
 [Leicht]  [Normal]  [Veteran]                                  [X]

 Normal
 Schnellere Reaktion und gezielte Salven.
 Gefährliche Gegner, mit kurzen Feuerpausen.
 Gilt für die Bots beider Fraktionen.
 · Stimmen: 2
 ▸ Abstimmen
```

After the vote the sidebar reads `STÄRKE DER BOTS  Normal`, or `Normal / Veteran` on a tie, and before any vote the
configured default. At round start chat says `Stärke der Bots in dieser Runde: Normal.`

### Map vote (`Clone Wars · Abstimmung: Map`)

Unchanged apart from the item's name and the title.

### Unit viewer (`Clone Wars · Einheiten`)

The former class menu, without the bot cog and with nothing to decide.

```
 row 1  [X Schließen]   [Banner: Galaktische Republik]   .
 row 2   .
 row 3  [Klonsoldat          ]   [Schwerer Klonsoldat  ]
 row 4  [Klonaufklärer       ]   [Klonsanitäter        ]
 row 5   .
 row 6   .  [Blaster]  .  [F Fähigkeit]  .  [Q Fähigkeit]  .  [Werte]  .
```

- Banner tooltip: `Deine Fraktion. So kämpfen ihre Einheiten.` / `Deine Einheit wählst du beim Einsatz.`
- A card says `▸ Ansehen`, the shown one `✔ Angezeigt`.
- A click on a card shows its weapon, abilities and stats, and the action bar says
  `Für deinen ersten Einsatz vorgemerkt: Klonsanitäter`. The first deploy screen opens with that card marked. The
  player can still take any other there.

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
starts with the soldier marked, or with the role last looked at in the viewer, so a player who wants the soldier needs
one click on the yellow button.

## Tunables (`config.yml`, `respawn`)

| Key | Value | Meaning |
|---|---|---|
| `seconds` | 5 | wait after a death, unchanged |
| `auto-seconds` | 8, was 15 | untouched screen deploys this long after the death |
| `planning-seconds` | 20, new | deadline after the death once a unit card was clicked |
| `first-seconds` | 20, new | timer of the first deployment, which has no wait |

## What the prototype implements

- Lobby hotbar as above, the guide slot in `LobbyHotbar`, the bot vote as its own item, renamed votes and titles.
- Sidebar: faction (`Wird zugeteilt` without one) and the bot vote's standing. The class line is gone.
- Unit viewer instead of the class menu.
- First deployment and late joins through the deploy screen.
- Faster automatic redeployment and planning time after a card click, with one test beside the existing ones.
- The hint line and tooltips above.

## Left for later

- **Deploy screen art.** The window comes from `resourcepack/DeployArt.java`. Headings such as `1 Einheit` over the cards
  and `2 Einsatzort` over the map would help more than the hint line, but pack art cannot be checked without a client.
- **Fade into the first deploy screen.** The intro ends on a black frame and the screen now appears in a hard cut. The
  old fade from black into headquarters is removed with the automatic arrival.
- **`Los!` title and the opening chat lines** still fire when the battle begins, while players are on the deploy
  screen. They should move to the first landing.
- **Remembering the class** in `bc_player_settings`. Each round is a new game object, so the marked class falls back to
  the soldier every round. With the choice now made every round, a regular should find their usual class marked.
- **Unused art:** the `STERNENFRONT_CLASS_WITH_BOTS` overlay in `UiFont` and the pack.
- **An own icon for the bot vote.** Both votes use `MenuIcon.VOTE`. A new icon needs pack art and `packOverrides`.

## Considered and rejected

- **One `Abstimmungen` menu with a map row and a bot row.** Fewer hotbar items, but a new menu class, new public
  methods on `MapVote`, and one more layer between the item and the choice. Two named items reuse `VoteMenu` as it is.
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

## Decisions for Thomas

1. Are 8, 20 and 20 seconds right? `auto-seconds: 8` is the largest change in feel.
2. Should the lobby viewer keep marking a class for the first deploy screen, or only show?
3. Two vote items, or the combined menu once the bot vote has its own art?
4. Should the deploy screen art get step headings? That is the next piece of work and needs you in a client.
