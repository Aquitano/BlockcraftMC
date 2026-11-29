# Sternenfront screens

Every picture is a screenshot of the real 26.3 client on the `dev/verify` rig, 960 by 540 at GUI scale 2, with both
resource packs applied. None is rendered outside the game. This is the second set: each line names the finding of the
first UX review that the picture shows fixed, as `F1` to `F14`.

What the rig changes, so read the pictures with it in mind:

- `dev/verify/ui-shots-overrides.yml` stretches the waits (60 seconds to deploy instead of 5, 90 to the automatic
  deployment instead of 8) and the kill cam, and lets one bot kill pay 650 battle points. The texts and layouts are the
  game's own; only the numbers on the countdowns are larger. A countdown never shows more than 99.
- The client runs in English, so the kill cam names the sneak key `Left Shift`. A German client names it in German.
- The software renderer draws a few frames a second and lights item models darker than a graphics card does.
- A cursor resting on a slot shows its tooltip, as in play. Pictures without a tooltip have the cursor moved away.
- A fade is too short for this client to photograph while a menu closes, so only the arrival's fade is in the set.

## Waiting lobby

- [01-lobby-hotbar-faction.png](01-lobby-hotbar-faction.png): F9. Slot 1 held: `Rechtsklick · Fraktion wählen`, the click in yellow and the action in white.
- [02-lobby-hotbar-vote.png](02-lobby-hotbar-vote.png): F9. Slot 2 held: `Rechtsklick · Abstimmung über Bots und Map`.
- [03-lobby-hotbar-stats.png](03-lobby-hotbar-stats.png): F9. Slot 5 held: `Rechtsklick · Statistiken`, renamed from `Stats`.
- [04-lobby-hotbar-units.png](04-lobby-hotbar-units.png): F9. Slot 6 held: `Rechtsklick · Einheiten ansehen`.
- [05-lobby-hotbar-start.png](05-lobby-hotbar-start.png): F9. Slot 8 held, staff only: `Rechtsklick · Spiel starten`.
- [06-lobby-hotbar-hub.png](06-lobby-hotbar-hub.png): F9. Slot 9 held: `Rechtsklick · Zurück zur Hauptlobby`, renamed from `Zur Lobby`.
- [07-stats-menu.png](07-stats-menu.png): The stats menu, which the first set missed. Its title says `Statistiken` like the item, and a count of 1 reads as a 1.

## Faction menu

- [10-faction-menu.png](10-faction-menu.png): F10. `Wähle deine Fraktion` beside the close button, and under the portraits `Ohne Wahl teilen wir dich einer Seite zu`.
- [11-faction-menu-hover-republic.png](11-faction-menu-hover-republic.png): F10. The Republic card's tooltip is three short lines and leaves the other portrait and both names in sight.
- [12-faction-menu-hover-separatists.png](12-faction-menu-hover-separatists.png): F10. The Separatist card's tooltip.

## Vote screen

- [20-vote-screen.png](20-vote-screen.png): F11. Before any vote. Each heading says its shelf takes one vote; under it `Ohne Stimmen gilt Normal` and `Noch keine Stimme von dir`. Every card counts its votes. The foot explains the star and the frame.
- [21-vote-screen-hover-bots.png](21-vote-screen-hover-bots.png): Tooltip of a bot strength card.
- [22-vote-screen-hover-map.png](22-vote-screen-hover-map.png): Tooltip of a map card.
- [23-vote-screen-voted.png](23-vote-screen-voted.png): F11. After voting Veteran and Sturmwerft: `Deine Stimme: Veteran` and `Deine Stimme: Sturmwerft` under the headings, both own cards framed, their counts gold beside the leader's star.
- [24-vote-screen-voted-hover-own.png](24-vote-screen-voted-hover-own.png): Tooltip of the player's own leading card.
- [25-vote-screen-four-maps.png](25-vote-screen-four-maps.png): F12. Chance and three maps on wide cards. `Testgelände`, a copy of Tessar the rig named so, is written out in full.

## Unit viewer

- [30-unit-viewer.png](30-unit-viewer.png): F13. Titled `Einheitenvorschau`, the faction's name beside the gold banner, `Klick · nächste Waffe ansehen` on the weapon's row, and at the foot `Deine Einheit wählst du beim Einsatz`.
- [31-unit-viewer-hover-banner-no-faction.png](31-unit-viewer-hover-banner-no-faction.png): Banner tooltip before a faction is chosen: which side the player would get now.
- [32-unit-viewer-hover-banner-faction.png](32-unit-viewer-hover-banner-faction.png): Banner tooltip once the faction is chosen.
- [33-unit-viewer-hover-card.png](33-unit-viewer-hover-card.png): Tooltip of a class card that is not shown: `Klicken · Ansehen`.
- [34-unit-viewer-heavy.png](34-unit-viewer-heavy.png): After a click on `Schwer`: frame and read-out follow.
- [35-unit-viewer-hover-weapon.png](35-unit-viewer-hover-weapon.png): F14. Weapon tooltip: no `Unbreakable` line, range in `m` as in the panel, and `Klicken · Nächste Waffe ansehen`.
- [36-unit-viewer-weapon-changed.png](36-unit-viewer-weapon-changed.png): After that click: the A280 and its stats.
- [37-unit-viewer-hover-ability.png](37-unit-viewer-hover-ability.png): Ability tooltip: what it does and its key.
- [38-unit-viewer-hover-stats.png](38-unit-viewer-hover-stats.png): F14. Stats tooltip, range in `m` like the panel behind it.

## Deploy screen at round start

- [40-deploy-unit-view-first.png](40-deploy-unit-view-first.png): F2, F3, F5. Unit view with no wait. The heading says `Deine Einheit`, not a step. Three lines stand at fixed places above the button: how the cards choose, the order `Soldat · Hauptquartier · Kostenlos`, and `Ohne Klick in 89 s als Klonsoldat`. The button says `Zum Hauptquartier einsetzen`. Every class name is white; the heroes the player cannot pay for stay dim with padlocks.
- [41-deploy-unit-view-hover-class.png](41-deploy-unit-view-hover-class.png): F5. Class card tooltip, four short lines.
- [42-deploy-unit-view-hover-hero-locked.png](42-deploy-unit-view-hover-hero-locked.png): F5. Hero tooltip while the player cannot pay for it.
- [43-deploy-unit-view-hero-refused.png](43-deploy-unit-view-hero-refused.png): F4. A click on that hero: `Obi-Wan: dir fehlen 600 KP.` and under it `Du startest als Klonsoldat.`
- [44-deploy-unit-view-class-changed.png](44-deploy-unit-view-class-changed.png): F2. After a click on `Schwer`: frame, loadout, order line and the fallback class in the status line all follow.
- [45-deploy-unit-view-hover-spawn-card.png](45-deploy-unit-view-hover-spawn-card.png): F3. The card under the cards is headed `Einsatzort ändern`; its tooltip names the current spawn.
- [47-deploy-unit-view-hover-close.png](47-deploy-unit-view-hover-close.png): Close cross tooltip: the countdown goes on and the planner opens the menu again.
- [50-deploy-map-view-first.png](50-deploy-map-view-first.png): F3. Map view. Heading `Dein Einsatzort`, the star's reason with the spawn's name (`Hauptquartier empfohlen · kein Posten offen`), and beside the map `Ein Klick auf einen offenen Ort setzt dich dort ein.`
- [51-deploy-map-view-hover-locked.png](51-deploy-map-view-hover-locked.png): Tooltip of a locked post.
- [52-deploy-map-view-spawn-refused.png](52-deploy-map-view-spawn-refused.png): F4. A click on it: `Posten A ist neutral.` and `Wähle das Hauptquartier.` The button still says `Zum Hauptquartier einsetzen`.

## Kill cam and the deploy screen after a death

- [60-killcam-deploy-screen-open.png](60-killcam-deploy-screen-open.png): F1, F6. After a death by a droid. The header says `Ausgeschaltet von B2-Superkampfdroide 11`. The button is an action, `Einsatz vormerken: Hauptquartier`; the wait stands apart as `Bereit in 59 s`. Beside the map: `Ein Klick auf einen offenen Ort merkt den Einsatz dort vor.`
- [61-killcam-menu-closed.png](61-killcam-menu-closed.png): F6. Menu closed: the killer and the reopen key on a dark plate.
- [62-killcam-menu-closed-later.png](62-killcam-menu-closed-later.png): Forty ticks later the line is still there.
- [63-deploy-map-view-wait.png](63-deploy-map-view-wait.png): F1. The same screen a few seconds on: the status line counts down, nothing else moves.
- [64-deploy-map-view-hover-unit-card.png](64-deploy-map-view-hover-unit-card.png): F3. The card under the map is headed `Einheit wechseln`; its tooltip names the current unit.
- [54-deploy-map-view-wait-hover-spawn.png](54-deploy-map-view-wait-hover-spawn.png): F1. The starred spawn's tooltip during the wait: `Bereit in 56 s`, the status line's own number, and `Einsatz hier vormerken`.
- [55-deploy-map-view-queued.png](55-deploy-map-view-queued.png): F1, F2. Queued: the order line turns green, the status says `Einsatz vorgemerkt · noch 43 s`, the button `Vorgemerkt: Hauptquartier`, and the click instruction is gone.
- [56-deploy-map-view-queued-hover-button.png](56-deploy-map-view-queued-hover-button.png): F1. The button's tooltip counts the same seconds as the status line.
- [74-overview-menu-closed.png](74-overview-menu-closed.png): F6. A death without a killer, menu closed over the overview: `Bereit in 59 s · Rechtsklick mit dem Einsatzplaner · Menü öffnen` on the dark plate, and the held item named as a prompt.
- [72-deploy-map-view-auto-timer.png](72-deploy-map-view-auto-timer.png): F1, F3. Wait over, nothing queued: `Zu Posten C einsetzen`, `Posten C empfohlen · gerade eingenommen` and `Ohne Klick in 29 s als Klonsoldat`.
- [73-deploy-unit-view-auto-timer.png](73-deploy-unit-view-auto-timer.png): The same state in the unit view.

## A hero, paid for

- [65-deploy-unit-view-with-points.png](65-deploy-unit-view-with-points.png): F5. Unit view after a death with 650 battle points: the hero and elite names turn white, their prices gold, the padlocks are gone.
- [66-deploy-unit-view-hover-hero-open.png](66-deploy-unit-view-hover-hero-open.png): F5. Hero tooltip once the player can pay: six short lines.
- [67-deploy-unit-view-hero-picked.png](67-deploy-unit-view-hero-picked.png): F2. Hero picked during the wait: `Ohne Klick: Start als Klonsoldat`, the order `Obi-Wan · Hauptquartier · 600 KP` in gold, `Bereit in 51 s`, and the button `Einsatz vormerken: Hauptquartier`.
- [68-deploy-unit-view-hero-hover-button.png](68-deploy-unit-view-hero-hover-button.png): F2, F5. Button tooltip with the hero picked: four lines, the click confirms the cost.
- [69-deploy-map-view-hero-picked.png](69-deploy-map-view-hero-picked.png): Map view with the hero picked: the same three lines.
- [70-deploy-map-view-hero-hover-spawn.png](70-deploy-map-view-hero-hover-spawn.png): F1. The spawn's tooltip with the hero picked: the status line's seconds, the click and the cost.
- [71-deploy-map-view-confirmed.png](71-deploy-map-view-confirmed.png): F2. Confirmed: `Obi-Wan · Hauptquartier · 600 KP` in green over `Einsatz vorgemerkt · noch 46 s`.

## Landings

- [81-landing-craft-ride.png](81-landing-craft-ride.png): F8. The ride at round start: `Landeanflug · die Türen öffnen sich gleich`, no planner in the hand or on the hotbar.
- [82-landing-craft-set-down.png](82-landing-craft-set-down.png): F7. Set down at headquarters: `Los!`, the objective `Hauptquartier · Erobere Posten B` on a line of its own, and chat lines short enough to end left of the weapon's name.
- [84-landing-drop-hover.png](84-landing-drop-hover.png): F8. Drop: the craft hovers over the post, `Landeanflug` still on screen, no planner.
- [85-landing-drop-landed.png](85-landing-drop-landed.png): F8. Dropped: the same `Los!` cue as the craft landing, with the objective line.
- [86-landing-arrival-fade.png](86-landing-arrival-fade.png): F8. Arrival on Tessar, mid-fade: no planner label, no hint to open a menu.
- [87-landing-arrival-landed.png](87-landing-arrival-landed.png): F7, F8. Arrived: `Los!`, the objective line and the short chat lines.
- [88-field-as-hero.png](88-field-as-hero.png): F7. On the field as Obi-Wan: the chat lines stay left of the guard meter and the saber's name, and the leap tile says `2x Springen` under `Machtsprung`.
