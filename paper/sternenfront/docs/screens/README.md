# Sternenfront screens

Every picture is a screenshot of the real 26.3 client on the `dev/verify` rig, 960 by 540 at GUI scale 2, with both
resource packs applied. None is rendered outside the game. This is the fourth set. Each line names the finding the
picture shows fixed: `F1` to `F14` from the first UX review, `N1` to `N5` for the new findings of the second, and `T1`
to `T10` for the ten of the third. A line without a `T` is a picture the third review left as it was.

What the rig changes, so read the pictures with it in mind:

- `dev/verify/ui-shots-overrides.yml` stretches the waits (60 seconds to deploy instead of 5, 90 to the automatic
  deployment instead of 8) and the kill cam. The texts and layouts are the game's own; only the numbers on the
  countdowns are larger. A countdown never shows more than 99.
- The battle points in the hero pictures come from three bot kills the server console credited to the player at the
  rig's 650 points a kill, since the software client cannot aim. The prices are the game's.
- The client runs in English with the default bindings, so it names the sneak key `Left Shift` and the mouse buttons
  `Left Button` and `Right Button`. A German client names them in German, and any client names what it has bound.
- This rig had one map, Wrack von Tessar, so the map shelf was not voted on and the Separatist pictures show the same
  map from the other side.
- The software renderer draws a few frames a second and lights item models darker than a graphics card does.
- A cursor resting on a slot shows its tooltip, as in play. Pictures without a tooltip have the cursor moved away,
  except 39 and 52, where the menu reopened under the cursor before it had moved.
- The pictures come from several rounds on Sturmwerft and on Wrack von Tessar, so the map behind a screen changes.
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
- [21-vote-screen-hover-bots.png](21-vote-screen-hover-bots.png): T9. Tooltip of a bot strength card: `Leicht`, `Zum Üben` and `Klicken · Wählen`. It reaches into the middle card and leaves the right one free.
- [22-vote-screen-hover-map.png](22-vote-screen-hover-map.png): N4. Tooltip of a map card: the name, its builders and the click. Not shot again, since this rig had one map: the click line now reads `Klicken · Wählen` as on the bot cards.
- [23-vote-screen-voted.png](23-vote-screen-voted.png): F11. After voting Veteran and Sturmwerft: `Deine Stimme: Veteran` and `Deine Stimme: Sturmwerft` under the headings, both own cards framed, their counts gold beside the leader's star.
- [24-vote-screen-voted-hover-own.png](24-vote-screen-voted-hover-own.png): T9. Tooltip of the player's own bot card: `Veteran`, `Für Geübte`, `Deine Stimme` and the click.
- [25-vote-screen-four-maps.png](25-vote-screen-four-maps.png): F12. Chance and three maps on wide cards. `Testgelände`, a copy of Tessar the rig named so, is written out in full.

## Unit viewer

- [30-unit-viewer.png](30-unit-viewer.png): F13. The toolbar has the faction's name in its middle and the start button on its right, here `Startklasse gemerkt` since the shown class is the start class. The foot says `Nur Vorschau · Startklasse: Soldat`.
- [31-unit-viewer-hover-banner-no-faction.png](31-unit-viewer-hover-banner-no-faction.png): Tooltip of the faction's name before a faction is chosen: which side the player would get now.
- [32-unit-viewer-hover-banner-faction.png](32-unit-viewer-hover-banner-faction.png): The same tooltip once the faction is chosen.
- [33-unit-viewer-hover-card.png](33-unit-viewer-hover-card.png): F13. Tooltip of a class card that is not shown: `Klicken · Nur ansehen`.
- [34-unit-viewer-heavy.png](34-unit-viewer-heavy.png): F13. After a click on `Schwer`: frame and read-out follow, the button now offers `Startklasse merken`, and the foot still says `Startklasse: Soldat`.
- [34a-unit-viewer-hover-start-button.png](34a-unit-viewer-hover-start-button.png): F13. The button's tooltip: `Als Startklasse merken`, and that the round's first deployment then begins as the heavy.
- [34b-unit-viewer-start-set.png](34b-unit-viewer-start-set.png): F13. After a click on it: `Startklasse gemerkt`, and the foot says `Startklasse: Schwer`.
- [34c-unit-viewer-hover-start-set.png](34c-unit-viewer-hover-start-set.png): F13. The button's tooltip once set: `✔ Startklasse`.
- [35-unit-viewer-hover-weapon.png](35-unit-viewer-hover-weapon.png): F14. Weapon tooltip: range in `m` as in the panel, and `Klicken · Waffe für diese Runde wechseln`, which is what the click does.
- [36-unit-viewer-weapon-changed.png](36-unit-viewer-weapon-changed.png): After that click: the A280 and its stats. The row says `Klick · Waffe wechseln`.
- [37-unit-viewer-hover-ability.png](37-unit-viewer-hover-ability.png): Ability tooltip: what it does and its key.
- [38-unit-viewer-hover-stats.png](38-unit-viewer-hover-stats.png): F14. Stats tooltip, range in `m` like the panel behind it.

## Deploy screen at round start

- [39-deploy-unit-view-first-wait.png](39-deploy-unit-view-first-wait.png): T10. The first deploy screen of a round whose intro was skipped at once: it waits until the chat lines of the round's start have left the screen, here its last second as `Bereit in 1 s · Ort jetzt wählen`, and the button queues. After an intro watched to its end there is no wait.
- [40-deploy-unit-view-first.png](40-deploy-unit-view-first.png): F2, F3, T4. Unit view once that wait is over. Three lines stand above the button: how the cards choose, the order `Soldat · Hauptquartier · Kostenlos`, and `Einsatz in … s: Soldat · Hauptquartier`, the countdown to the timer's deployment with the class and the spawn it takes. The button says `Zum Hauptquartier einsetzen`.
- [41-deploy-unit-view-hover-class.png](41-deploy-unit-view-hover-class.png): F5. Class card tooltip, four short lines.
- [42-deploy-unit-view-hover-hero-locked.png](42-deploy-unit-view-hover-hero-locked.png): F5. Hero tooltip while the player cannot pay: three lines, which end above the spawn card and the order.
- [43-deploy-unit-view-hero-refused.png](43-deploy-unit-view-hero-refused.png): T3. A click on that hero: only the reason, `Obi-Wan: dir fehlen 600 KP`, in red, and under it the order the player still has, `Soldat · Hauptquartier · Kostenlos`.
- [44-deploy-unit-view-class-changed.png](44-deploy-unit-view-class-changed.png): F2. After a click on `Schwer`: frame, loadout, order line and the class in the status line all follow.
- [45-deploy-unit-view-hover-spawn-card.png](45-deploy-unit-view-hover-spawn-card.png): F3. The card under the cards is headed `Einsatzort ändern`; its tooltip names the current spawn.
- [47-deploy-unit-view-hover-close.png](47-deploy-unit-view-hover-close.png): Close cross tooltip: the countdown goes on and the planner opens the menu again.
- [50-deploy-map-view-first.png](50-deploy-map-view-first.png): F3, T5. Map view. Beside the map, under the list, the star with `Hauptquartier empfohlen` and `kein Posten offen`, then `Marker auf der Karte anklicken. Du landest sofort dort.`
- [51-deploy-map-view-hover-locked.png](51-deploy-map-view-hover-locked.png): Tooltip of a locked post.
- [52-deploy-map-view-spawn-refused.png](52-deploy-map-view-spawn-refused.png): T3. A click on it: `Posten A ist neutral` in red over the order `Schwer · Hauptquartier · Kostenlos`. The star beside the map names the spawn to take.

## Kill cam and the deploy screen after a death

- [60-killcam-deploy-screen-open.png](60-killcam-deploy-screen-open.png): F1, F6, T4, T5. After a death by a droid. The header says `Ausgeschaltet von B2-Superkampfdroide 7`. The countdown says `Bereit in 60 s · Ort jetzt wählen`, and the help beside the map `Marker auf der Karte anklicken. Dein Einsatz dort wird vorgemerkt.` The button is `Einsatz vormerken: Hauptquartier`.
- [61-killcam-menu-closed.png](61-killcam-menu-closed.png): F6. Menu closed: the killer and the reopen key on a dark plate.
- [62-killcam-menu-closed-later.png](62-killcam-menu-closed-later.png): Forty ticks later the line is still there.
- [63-deploy-map-view-wait.png](63-deploy-map-view-wait.png): F1, T4. The same state for a Separatist after a death without a killer.
- [64-deploy-map-view-hover-unit-card.png](64-deploy-map-view-hover-unit-card.png): F3. The card under the map is headed `Einheit wechseln`; its tooltip names the current unit.
- [54-deploy-map-view-wait-hover-spawn.png](54-deploy-map-view-wait-hover-spawn.png): F2. With a free class, a spawn's tooltip during the wait offers the one click: `Einsatz hier vormerken`.
- [55-deploy-map-view-queued.png](55-deploy-map-view-queued.png): F1, F2. Queued by that click: the order line turns green, the status says `Einsatz vorgemerkt · noch 47 s`, the button `Vorgemerkt: Hauptquartier`, and the click instruction is gone while the star's reason stays.
- [56-deploy-map-view-queued-hover-button.png](56-deploy-map-view-queued-hover-button.png): F1. The button's tooltip counts the same seconds as the status line.
- [74-overview-menu-closed.png](74-overview-menu-closed.png): F6, N2. A death without a killer, menu closed over the overview. Not shot again: the rig's console lines covered the plate. The client's HUD read-out of this round has the line as `Bereit in 59 s · Ort jetzt wählen · Rechtsklick mit dem Einsatzplaner · Menü öffnen`; the picture still shows the wording before it.
- [72-deploy-map-view-auto-timer.png](72-deploy-map-view-auto-timer.png): T4, T5. Wait over, nothing queued: the status counts down to the timer's deployment, `Einsatz in 30 s: B2-Droide · Posten C`, over `Zu Posten C einsetzen`, and the help says `Du landest sofort dort.`
- [73-deploy-unit-view-auto-timer.png](73-deploy-unit-view-auto-timer.png): T4. The same state in the unit view, after the planning time a look at the units adds.

## A hero, paid for

- [65-deploy-unit-view-with-points.png](65-deploy-unit-view-with-points.png): F5. Unit view after a death with battle points: the hero and elite names turn white, their prices gold, the padlocks are gone.
- [66-deploy-unit-view-hover-hero-open.png](66-deploy-unit-view-hover-hero-open.png): F5. Hero tooltip once the player can pay: name, `600 KP · du hast 2.025` and `Klicken · Held wählen`. The spawn card and the order stay in sight.
- [66a-deploy-unit-view-hover-elite-open.png](66a-deploy-unit-view-hover-elite-open.png): F5. The elite card's tooltip, three lines as well.
- [67-deploy-unit-view-hero-picked.png](67-deploy-unit-view-hero-picked.png): F2. Hero picked during the wait: the notice names the free class the player starts as without a click, the order names Obi-Wan, the spawn and `600 KP` in gold, and the button says `Obi-Wan für 600 KP vormerken`.
- [67a-deploy-unit-view-jango-picked.png](67a-deploy-unit-view-jango-picked.png): T7. Jango picked, before anything is paid: under the rocket in his loadout, in amber, `Rakete verletzt auch dich`.
- [68-deploy-unit-view-hero-hover-button.png](68-deploy-unit-view-hero-hover-button.png): F2. The button's tooltip: the click confirms the deployment and the cost.
- [69-deploy-map-view-hero-picked.png](69-deploy-map-view-hero-picked.png): F2, T5. Map view with the hero picked. Beside the map: `Marker auf der Karte anklicken. Nur das Ziel. Der gelbe Knopf bestätigt.` The star's reason stands above it although the notice line holds the hero's fallback.
- [70-deploy-map-view-hero-hover-spawn.png](70-deploy-map-view-hero-hover-spawn.png): F2. A spawn's tooltip with the hero picked: `Klicken · Als Ziel wählen` and `Der gelbe Knopf bestätigt die Kosten.`
- [70a-deploy-map-view-hero-destination-set.png](70a-deploy-map-view-hero-destination-set.png): F2. After a click on the headquarters: it is framed as the destination, the order says `Obi-Wan · Hauptquartier · 600 KP`, nothing is bought and the button still asks.
- [70b-deploy-map-view-hero-hover-destination.png](70b-deploy-map-view-hero-hover-destination.png): F2. That spawn's tooltip: `✔ Ziel gewählt`, and again where to confirm.
- [71-deploy-map-view-confirmed.png](71-deploy-map-view-confirmed.png): F2. After a click on the button: the order in green over the green `Einsatz vorgemerkt` countdown.
- [71a-deploy-map-view-confirmed-clicked-again.png](71a-deploy-map-view-confirmed-clicked-again.png): T2. After a click on the green marker itself: nothing changed, the hero stays confirmed for the headquarters.
- [71b-deploy-map-view-new-destination.png](71b-deploy-map-view-new-destination.png): T1, T2. After a click on post B instead: the marker only moved the destination. The confirmation is gone, the order is gold again, the notice says `Neues Ziel · Kosten erneut bestätigen` and the button asks again with `Obi-Wan für 600 KP vormerken`.
- [71c-deploy-map-view-refused-with-hero.png](71c-deploy-map-view-refused-with-hero.png): T3. A click on a locked post with the hero still picked: `Posten C ist neutral` over the order `Obi-Wan · Posten B · 600 KP`, which is what the button would buy.

## Landings

- [80-landing-craft-fade.png](80-landing-craft-fade.png): The first frame after the deploy click at round start: menu and planner gone, the fade beginning.
- [81-landing-craft-ride.png](81-landing-craft-ride.png): F8. The ride: `Landeanflug · die Türen öffnen sich gleich`, no planner in the hand or on the hotbar.
- [82-landing-craft-set-down.png](82-landing-craft-set-down.png): F7, T10. Set down at headquarters: `Los!`, the objective `Hauptquartier · Erobere Posten B`, and no chat line beside the heat meter.
- [83-landing-controls-line.png](83-landing-controls-line.png): T6. A few seconds on: the controls stand where the objective stood, one line at a time, here for the heavy's repeater `Left Button halten · Dauerfeuer   Right Button halten · Zielen`. The client wrote both button names from its own bindings.
- [83a-landing-ability-keys.png](83a-landing-ability-keys.png): T6. The next line: `F · Schild aufstellen   Q · Sprengladung werfen`, both keys the client's own bindings for swapping hands and dropping. On a first landing `Gelbe Ecken zeigen dein Ziel` follows. The chat line is the round's radio.
- [84-landing-drop-hover.png](84-landing-drop-hover.png): T8. Drop: the hull fills the view and the line says `Absetzen läuft`, from boarding until the set-down.
- [85-landing-drop-landed.png](85-landing-drop-landed.png): F7, F8. Dropped as Jango: `Los!` and the objective line `Posten C Basar · Erobere Posten B`.
- [86-landing-arrival-fade.png](86-landing-arrival-fade.png): F8. Arrival on Tessar, mid-fade: no planner label, no hint to open a menu.
- [87-landing-arrival-landed.png](87-landing-arrival-landed.png): F7, F8. Arrived at the Separatists' headquarters, where no craft has room: the objective under the scoreline and nothing over the heat meter.
- [88-field-as-hero.png](88-field-as-hero.png): T6. On the field as Jango: `F · Raketensprung   Q · Rakete abfeuern` at the top, the keys again the client's bindings.
