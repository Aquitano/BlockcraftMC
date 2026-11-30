# Sternenfront screens

Every picture is a screenshot of the real 26.3 client on the `dev/verify` rig, 960 by 540 at GUI scale 2, with both
resource packs applied. None is rendered outside the game. This is the fifth set. Each line names the finding the
picture shows fixed: `F1` to `F14` from the first UX review, `N1` to `N5` for the new findings of the second, `T1`
to `T10` for the ten of the third, and `U1` to `U6` for the fourth round: `U1` a paid order that moved, `U2` the fixed
key letters, `U3` the unconfirmed paid pick, `U4` the fixed map's count, `U5` the control line over the kill cam, `U6`
Jango's weapon label. `V3` and `V4` are the fifth review's control lines and strike tile; its other two findings,
the deploy button's order and the chat line for a lost confirmation, need a spawn to close at one moment, which this
rig could not provoke.

What the rig changes, so read the pictures with it in mind:

- `dev/verify/ui-shots-overrides.yml` stretches the waits (60 seconds to deploy instead of 5, 90 to the automatic
  deployment instead of 8) and the kill cam. The texts and layouts are the game's own; only the numbers on the
  countdowns are larger. A countdown never shows more than 99.
- The battle points in the hero pictures come from bot kills the server console credited to the player at the
  rig's 650 points a kill, since the software client cannot aim. The prices are the game's.
- The client runs in English with the default bindings, so it names the sneak key `Left Shift` and the mouse buttons
  `Left Button` and `Right Button`. A German client names them in German, and any client names what it has bound.
- This rig had one map, Wrack von Tessar, so the map shelf was not voted on. The player was a Separatist in the
  first round and the server put them with the Republic in the next two, so the faction changes between pictures.
- The software renderer draws a few frames a second and lights item models darker than a graphics card does.
- A cursor resting on a slot shows its tooltip, as in play. Pictures without a tooltip have the cursor moved away,
  except 39 and 52, where the menu reopened under the cursor before it had moved.
- The pictures come from several rounds on Sturmwerft and on Wrack von Tessar, so the map behind a screen changes.
- Pictures 10 to 12, 20, 22 to 25, 74, 80, 81, 84 and 86 are from the set before: nothing in them changed.
- A fade lasts six ticks. The arrival's is caught half way; the craft's frame is its first, still light.

## Waiting lobby

- [01-lobby-hotbar-faction.png](01-lobby-hotbar-faction.png): F9. Slot 1 held: `Rechtsklick · Fraktion wählen`, the click in yellow and the action in white.
- [02-lobby-hotbar-vote.png](02-lobby-hotbar-vote.png): F9. Slot 2 held: `Rechtsklick · Abstimmung über Bots und Map`.
- [03-lobby-hotbar-stats.png](03-lobby-hotbar-stats.png): F9. Slot 5 held: `Rechtsklick · Statistiken`, renamed from `Stats`.
- [04-lobby-hotbar-units.png](04-lobby-hotbar-units.png): F9. Slot 6 held: `Rechtsklick · Einheiten ansehen`.
- [05-lobby-hotbar-start.png](05-lobby-hotbar-start.png): F9. Slot 8 held, staff only: `Rechtsklick · Spiel starten`.
- [06-lobby-hotbar-hub.png](06-lobby-hotbar-hub.png): F9. Slot 9 held: `Rechtsklick · Zurück zur Hauptlobby`, renamed from `Zur Lobby`.
- [07-stats-menu.png](07-stats-menu.png): N5. Titled `Deine Statistiken`. The blue button is written out as `Bestenliste`. The player is alone on the server, so there is no button to other players' stats; with others online a yellow `Alle Spieler` stands in the gap.

## Faction menu

- [10-faction-menu.png](10-faction-menu.png): F10. `Wähle deine Fraktion` beside the close button, and under the portraits `Ohne Wahl teilen wir dich einer Seite zu`.
- [11-faction-menu-hover-republic.png](11-faction-menu-hover-republic.png): F10. The Republic card's tooltip is three short lines and leaves the other portrait and both names in sight.
- [12-faction-menu-hover-separatists.png](12-faction-menu-hover-separatists.png): F10. The Separatist card's tooltip.

## Vote screen

- [20-vote-screen.png](20-vote-screen.png): F11. Before any vote, every rule on the screen: `für beide Fraktionen` beside the title, `Ohne Stimmen gilt Normal` under the bots' heading, `ohne Stimmen: Zufall` in the maps' heading, and at the foot the star with `Gleichstand: Zufall`.
- [21-vote-screen-hover-bots.png](21-vote-screen-hover-bots.png): T9, U4. Tooltip of a bot strength card: `Leicht`, `Zum Üben` and `Klicken · Wählen`. It reaches into the middle card and leaves the right one free. Under it the map is fixed, `Steht fest: Tessar`, and its card no longer counts `0 Stimmen`.
- [22-vote-screen-hover-map.png](22-vote-screen-hover-map.png): N4. Tooltip of a map card: the name, its builders and the click. Not shot again, since this rig had one map: the click line now reads `Klicken · Wählen` as on the bot cards.
- [23-vote-screen-voted.png](23-vote-screen-voted.png): F11. After voting Veteran and Sturmwerft: `Deine Stimme: Veteran` and `Deine Stimme: Sturmwerft` under the headings, both own cards framed, their counts gold beside the leader's star.
- [24-vote-screen-voted-hover-own.png](24-vote-screen-voted-hover-own.png): T9. Tooltip of the player's own bot card: `Veteran`, `Für Geübte`, `Deine Stimme` and the click.
- [25-vote-screen-four-maps.png](25-vote-screen-four-maps.png): F12. Chance and three maps on wide cards. `Testgelände`, a copy of Tessar the rig named so, is written out in full.

## Unit viewer

- [30-unit-viewer.png](30-unit-viewer.png): F13, U2. The toolbar has the faction's name in its middle and the start button on its right, here `Startklasse gemerkt` since the shown class is the start class. The foot says `Nur Vorschau · Startklasse: Soldat`. Under each ability stands the action its key is bound to by default, `Hände tauschen` and `Fallen lassen`, where `Taste F` and `Taste Q` stood; so in every picture of this section.
- [31-unit-viewer-hover-banner-no-faction.png](31-unit-viewer-hover-banner-no-faction.png): Tooltip of the faction's name before a faction is chosen: which side the player would get now.
- [32-unit-viewer-hover-banner-faction.png](32-unit-viewer-hover-banner-faction.png): The same tooltip once the faction is chosen.
- [33-unit-viewer-hover-card.png](33-unit-viewer-hover-card.png): F13. Tooltip of a class card that is not shown: `Klicken · Nur ansehen`.
- [34-unit-viewer-heavy.png](34-unit-viewer-heavy.png): F13. After a click on `Schwer`: frame and read-out follow, the button now offers `Startklasse merken`, and the foot still says `Startklasse: Soldat`.
- [34a-unit-viewer-hover-start-button.png](34a-unit-viewer-hover-start-button.png): F13. The button's tooltip: `Als Startklasse merken`, and that the round's first deployment then begins as the heavy.
- [34b-unit-viewer-start-set.png](34b-unit-viewer-start-set.png): F13. After a click on it: `Startklasse gemerkt`, and the foot says `Startklasse: Schwer`.
- [34c-unit-viewer-hover-start-set.png](34c-unit-viewer-hover-start-set.png): F13. The button's tooltip once set: `✔ Startklasse`.
- [35-unit-viewer-hover-weapon.png](35-unit-viewer-hover-weapon.png): F14. Weapon tooltip: range in `m` as in the panel, and `Klicken · Waffe für diese Runde wechseln`, which is what the click does.
- [36-unit-viewer-weapon-changed.png](36-unit-viewer-weapon-changed.png): After that click: the A280 and its stats. The row says `Klick · Waffe wechseln`.
- [37-unit-viewer-hover-ability.png](37-unit-viewer-hover-ability.png): U2. Ability tooltip: what it does and, at its foot, the key the client has bound.
- [38-unit-viewer-hover-stats.png](38-unit-viewer-hover-stats.png): F14. Stats tooltip, range in `m` like the panel behind it.

## Deploy screen at round start

- [39-deploy-unit-view-first-wait.png](39-deploy-unit-view-first-wait.png): T10. The first deploy screen of a round whose intro was skipped at once: it waits until the chat lines of the round's start have left the screen, here its last second as `Bereit in 1 s · Ort jetzt wählen`, and the button queues. After an intro watched to its end there is no wait.
- [40-deploy-unit-view-first.png](40-deploy-unit-view-first.png): F2, F3, T4, U2. Unit view once that wait is over, for a Separatist. Three lines stand above the button: how the cards choose, the order `B1-Droide · Hauptquartier · Kostenlos`, and `Einsatz in … s: B1-Droide · Hauptquartier`, the countdown to the timer's deployment with the class and the spawn it takes. The button says `Zum Hauptquartier einsetzen`. The loadout names the abilities' actions, `Hände tauschen` and `Fallen lassen`, as in every deploy picture from here on.
- [41-deploy-unit-view-hover-class.png](41-deploy-unit-view-hover-class.png): F5. Class card tooltip, four short lines.
- [42-deploy-unit-view-hover-hero-locked.png](42-deploy-unit-view-hover-hero-locked.png): F5. Hero tooltip while the player cannot pay: three lines, which end above the spawn card's text and the order.
- [43-deploy-unit-view-hero-refused.png](43-deploy-unit-view-hero-refused.png): T3. A click on that hero: only the reason, `Jango: dir fehlen 600 KP`, in red, and under it the order the player still has, `B1-Droide · Hauptquartier · Kostenlos`.
- [44-deploy-unit-view-class-changed.png](44-deploy-unit-view-class-changed.png): F2. After a click on `B2-Droide`: frame, loadout, order line and the class in the status line all follow.
- [45-deploy-unit-view-hover-spawn-card.png](45-deploy-unit-view-hover-spawn-card.png): F3. The card under the cards is headed `Einsatzort ändern`; its tooltip names the current spawn.
- [47-deploy-unit-view-hover-close.png](47-deploy-unit-view-hover-close.png): Close cross tooltip: the countdown goes on and the planner opens the menu again.
- [50-deploy-map-view-first.png](50-deploy-map-view-first.png): F3, T5. Map view at a round's start, for the Republic. Beside the map, under the list, the star with `Hauptquartier empfohlen` and `kein Posten offen`, then `Marker auf der Karte anklicken. Du landest sofort dort.`
- [51-deploy-map-view-hover-locked.png](51-deploy-map-view-hover-locked.png): Tooltip of a locked post.
- [52-deploy-map-view-spawn-refused.png](52-deploy-map-view-spawn-refused.png): T3. A click on it: `Posten A ist neutral` in red over the order `Schwer · Hauptquartier · Kostenlos`. The star beside the map names the spawn to take.

## Kill cam and the deploy screen after a death

- [60-killcam-deploy-screen-open.png](60-killcam-deploy-screen-open.png): F1, F6, T4, T5. After a death by a clone. The header says `Ausgeschaltet von Schwerer Klonsoldat 2`. The countdown says `Bereit in 59 s · Ort jetzt wählen`, and the help beside the map `Marker auf der Karte anklicken. Dein Einsatz dort wird vorgemerkt.` The button is `Einsatz vormerken: Hauptquartier`.
- [61-killcam-menu-closed.png](61-killcam-menu-closed.png): F6, U5. Menu closed: the killer and the reopen key on a dark plate. The player died three seconds after landing as Obi-Wan, and no control line of that landing stands over the kill cam, as one did in the picture before this one.
- [62-killcam-menu-closed-later.png](62-killcam-menu-closed-later.png): Two seconds later the line is still there, and still no control line.
- [63-deploy-map-view-wait.png](63-deploy-map-view-wait.png): F1, T4. The same state after a death without a killer: no name in the header.
- [64-deploy-map-view-hover-unit-card.png](64-deploy-map-view-hover-unit-card.png): F3. The card under the map is headed `Einheit wechseln`; its tooltip names the current unit.
- [54-deploy-map-view-wait-hover-spawn.png](54-deploy-map-view-wait-hover-spawn.png): F2. With a free class, a spawn's tooltip during the wait offers the one click: `Einsatz hier vormerken`.
- [55-deploy-map-view-queued.png](55-deploy-map-view-queued.png): F1, F2. Queued by that click: the order line turns green, the status says `Einsatz vorgemerkt · noch 45 s`, the button `Vorgemerkt: Hauptquartier`, and the click instruction is gone while the star's reason stays.
- [56-deploy-map-view-queued-hover-button.png](56-deploy-map-view-queued-hover-button.png): F1. The button's tooltip counts the same seconds as the status line.
- [74-overview-menu-closed.png](74-overview-menu-closed.png): F6, N2. A death without a killer, menu closed over the overview. Not shot again: the rig's console lines covered the plate. The client's HUD read-out of this round has the line as `Bereit in 59 s · Ort jetzt wählen · Rechtsklick mit dem Einsatzplaner · Menü öffnen`; the picture still shows the wording before it.
- [72-deploy-map-view-auto-timer.png](72-deploy-map-view-auto-timer.png): T4, T5. Wait over, nothing queued: the status counts down to the timer's deployment, `Einsatz in 24 s: Schwer · Posten B`, over `Zu Posten B einsetzen`, and the help says `Du landest sofort dort.`
- [73-deploy-unit-view-auto-timer.png](73-deploy-unit-view-auto-timer.png): T4. The same kind of state in the unit view, at a round's start: `Einsatz in 45 s: Schwer · Hauptquartier`.

## A hero, paid for

- [65-deploy-unit-view-with-points.png](65-deploy-unit-view-with-points.png): F5. Unit view after a death with battle points: the hero and elite names turn white, their prices gold, the padlocks are gone. The free class is still queued from picture 55, so the order is green.
- [66-deploy-unit-view-hover-hero-open.png](66-deploy-unit-view-hover-hero-open.png): F5. Hero tooltip once the player can pay: name, `600 KP · du hast 2.800` and `Klicken · Held wählen`. The spawn card and the order stay in sight.
- [66a-deploy-unit-view-hover-elite-open.png](66a-deploy-unit-view-hover-elite-open.png): F5. The elite card's tooltip, three lines as well.
- [67-deploy-unit-view-hero-picked.png](67-deploy-unit-view-hero-picked.png): F2, U3. Hero picked during the wait: the notice says `Ohne Bestätigung: kostenlos als B2-Droide`, the order names Dooku, the spawn and `600 KP` in gold, and the button says `Dooku für 600 KP vormerken`.
- [67a-deploy-unit-view-hero-picked-timer.png](67a-deploy-unit-view-hero-picked-timer.png): U3. The same once the wait is over, for the Republic: `Ohne Bestätigung: kostenlos als Schwer` stands over the order `Obi-Wan · Posten B · 600 KP` and the countdown `Einsatz in 80 s: Schwer · Posten B`, where the notice used to say only how the cards choose. It replaces the picture of Jango in this state; pictures 71a to 71c show his loadout.
- [68-deploy-unit-view-hero-hover-button.png](68-deploy-unit-view-hero-hover-button.png): F2. The button's tooltip: the click confirms the deployment and the cost.
- [69-deploy-map-view-hero-picked.png](69-deploy-map-view-hero-picked.png): F2, T5, U3. Map view with the hero picked. Beside the map: `Marker auf der Karte anklicken. Nur das Ziel. Der gelbe Knopf bestätigt.` The star's reason stands above it, and the notice line says whom the player lands as without a confirmation.
- [70-deploy-map-view-hero-hover-spawn.png](70-deploy-map-view-hero-hover-spawn.png): F2. A spawn's tooltip with the hero picked: `Klicken · Als Ziel wählen` and `Der gelbe Knopf bestätigt die Kosten.`
- [70a-deploy-map-view-hero-destination-set.png](70a-deploy-map-view-hero-destination-set.png): F2. After a click on the headquarters: it is framed as the destination, the order says `Dooku · Hauptquartier · 600 KP`, nothing is bought and the button still asks.
- [70b-deploy-map-view-hero-hover-destination.png](70b-deploy-map-view-hero-hover-destination.png): F2. That spawn's tooltip: `✔ Ziel gewählt`, and again where to confirm.
- [71-deploy-map-view-confirmed.png](71-deploy-map-view-confirmed.png): F2. After a click on the button: the order in green over the green `Einsatz vorgemerkt` countdown.
- [71a-deploy-map-view-confirmed-clicked-again.png](71a-deploy-map-view-confirmed-clicked-again.png): T2, T7, U6. Jango confirmed for the headquarters, after a click on the green marker itself: nothing changed. His weapon reads `Zwei WESTAR-34` without an ellipsis, over `Rakete verletzt auch dich` under the rocket.
- [71b-deploy-map-view-new-destination.png](71b-deploy-map-view-new-destination.png): T1, T2. After a click on the landing instead: the marker only moved the destination. The confirmation is gone, the order is gold again, the notice says `Neues Ziel · Kosten erneut bestätigen` and the button asks again with `Jango für 600 KP vormerken`. The game shows the same notice when it moves a confirmed paid order itself because its spawn closed (U1), which this rig could not provoke.
- [71c-deploy-map-view-refused-with-hero.png](71c-deploy-map-view-refused-with-hero.png): T3. A click on a locked post with the hero still picked: `Posten C gehört dem Gegner` over the order `Jango · Landung bei B · 600 KP`, which is what the button would buy.

## Landings

- [80-landing-craft-fade.png](80-landing-craft-fade.png): The first frame after the deploy click at round start: menu and planner gone, the fade beginning.
- [81-landing-craft-ride.png](81-landing-craft-ride.png): F8. The ride: `Landeanflug · die Türen öffnen sich gleich`, no planner in the hand or on the hotbar.
- [82-landing-craft-set-down.png](82-landing-craft-set-down.png): F7, T10, U2. Set down at post B: the objective `Posten B Wrack · Erobere Posten C` and no chat line beside the heat meter. The ability tiles in the corner show the icons and names and no key. `Los!` had left the screen before this frame.
- [83-landing-controls-line.png](83-landing-controls-line.png): T6. From the set before. A few seconds on: the controls stand where the objective stood, one line at a time, here for the B2's blaster `Left Button halten · Dauerfeuer   Right Button halten · Zielen`. The client wrote both button names from its own bindings.
- [83a-landing-ability-keys.png](83a-landing-ability-keys.png): T6, U2, V3. The next line, for the Republic's soldier: `F · Thermaldetonator   Q · Adrenalin`, both keys the client's own bindings for swapping hands and dropping, and both names the ones on the tiles in the corner. On a first landing `Gelbe Ecken zeigen dein Ziel` follows. This is the player's second landing: they fell a second after the first, before any control line, and read all three lines now.
- [84-landing-drop-hover.png](84-landing-drop-hover.png): T8. Drop: the hull fills the view and the line says `Absetzen läuft`, from boarding until the set-down.
- [85-landing-drop-landed.png](85-landing-drop-landed.png): F7, F8, U2. Dropped as Jango: the objective line `Landungsschiff · Erobere Posten B`, and tiles without keys.
- [86-landing-arrival-fade.png](86-landing-arrival-fade.png): F8. Arrival on Tessar, mid-fade: no planner label, no hint to open a menu.
- [87-landing-arrival-landed.png](87-landing-arrival-landed.png): F7, F8, U2. Arrived at the Separatists' headquarters as Dooku: `Los!`, the objective under the scoreline and nothing over the guard meter. The leap's tile says `2x Springen` under its name and has no space bar badge.
- [88-field-as-hero.png](88-field-as-hero.png): U2. On the field as Jango, a second after picture 85: the tiles for `Handgelenkrakete` and `Raketenrucksack` without `Q` and `F`. He fell before his control lines came up.
- [89-field-strike-tile.png](89-field-strike-tile.png): V4. A kill streak's strike, framed in gold above the two abilities: `Orbitalschlag` over `Geduckt` and `Hände tauschen`.

## Key badges and the aimed crosshair

Shot after the fifth set, with the default bindings. The owner asked for the key badges back, so pictures 82 to 89
show the tiles as they were for one round of review, without them.

- [90-field-ability-keys.png](90-field-ability-keys.png): The Republic's soldier on the field: `Q` on the tile for `Adrenalin` and `F` on the one for `Thermaldetonator`, each badge in its tile's top-left corner, and the landing's line `F · Thermaldetonator   Q · Adrenalin` above, which names the client's own bindings.
- [91-aimed-fire-early.png](91-aimed-fire-early.png): Sights up and the trigger held with the EE-3 carbine, two cells of heat: the crosshair's ticks at their tightest.
- [92-aimed-fire-late.png](92-aimed-fire-late.png): The same hold twelve ticks on, six cells of heat: the ticks have not moved. The server's aim held through this burst, so the frames show the steady state and not a gap bridged; a hero's tiles and the leap's and the strike's badges were not shot.
