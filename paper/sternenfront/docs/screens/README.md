# Sternenfront screens

Every picture is a screenshot of the real 26.3 client on the `dev/verify` rig, 960 by 540 at GUI scale 2, with both
resource packs applied. None is rendered outside the game.

What the rig changes, so read the pictures with it in mind:

- `dev/verify/ui-shots-overrides.yml` stretches the waits (25 seconds to deploy instead of 5, 90 to the automatic
  deployment instead of 8) and the kill cam, and lets one bot kill pay 650 battle points. The texts and layouts are the
  game's own; only the numbers on the countdowns are larger. The button's seconds stop at 99.
- The client runs in English, so the kill cam names the sneak key `Left Shift`. A German client names it in German.
- The software renderer draws a few frames a second and lights item models darker than a graphics card does.
- A cursor resting on a slot shows its tooltip, as in play. Pictures without a tooltip have the cursor moved away.

## Waiting lobby

- [01-lobby-hotbar-faction.png](01-lobby-hotbar-faction.png): Waiting lobby, slot 1 held: `Fraktion wählen · deine Seite`. The sidebar says a faction will be assigned and what the bot vote stands at.
- [02-lobby-hotbar-vote.png](02-lobby-hotbar-vote.png): Slot 2 held: `Abstimmung · Bots und Map`.
- [03-lobby-hotbar-stats.png](03-lobby-hotbar-stats.png): Slot 5 held: `Stats`.
- [04-lobby-hotbar-units.png](04-lobby-hotbar-units.png): Slot 6 held: `Einheiten ansehen`.
- [05-lobby-hotbar-start.png](05-lobby-hotbar-start.png): Slot 8 held, staff only: `Spiel starten`.
- [06-lobby-hotbar-hub.png](06-lobby-hotbar-hub.png): Slot 9 held: `Zur Lobby`.

## Faction menu

- [10-faction-menu.png](10-faction-menu.png): Faction menu: one card per side.
- [11-faction-menu-hover-republic.png](11-faction-menu-hover-republic.png): Tooltip of the Republic card: who is in it, that the choice is the player's own, and the click.
- [12-faction-menu-hover-separatists.png](12-faction-menu-hover-separatists.png): Tooltip of the Separatist card.

## Vote screen

- [20-vote-screen.png](20-vote-screen.png): Vote screen before any vote: bot strength on top with `STANDARD` on the configured one, maps below.
- [21-vote-screen-hover-bots.png](21-vote-screen-hover-bots.png): Tooltip of a bot strength card: what it changes, that it applies to both sides' bots, its votes.
- [22-vote-screen-hover-map.png](22-vote-screen-hover-map.png): Tooltip of a map card: full name, builders, votes.
- [23-vote-screen-voted.png](23-vote-screen-voted.png): After voting Veteran and Tessar: both own cards framed white, their counts gold as `VORN: 1`; the sidebar follows.
- [24-vote-screen-voted-hover-own.png](24-vote-screen-voted-hover-own.png): Tooltip of the player's own leading card.
- [25-vote-screen-four-maps.png](25-vote-screen-four-maps.png): Chance and three maps: the wide cards, two to a row, own vote framed. The third map is a copy of Tessar the rig named `Testgelände`.

## Unit viewer

- [30-unit-viewer.png](30-unit-viewer.png): Unit viewer without a faction chosen: the shown class framed, its weapon, both abilities with their keys and its stats.
- [31-unit-viewer-hover-banner-no-faction.png](31-unit-viewer-hover-banner-no-faction.png): Banner tooltip before a faction is chosen: which side the player would get, and that the unit is chosen at deployment.
- [32-unit-viewer-hover-banner-faction.png](32-unit-viewer-hover-banner-faction.png): Banner tooltip once the faction is chosen.
- [33-unit-viewer-hover-card.png](33-unit-viewer-hover-card.png): Tooltip of a class card that is not shown: `Klicken · Ansehen`.
- [34-unit-viewer-heavy.png](34-unit-viewer-heavy.png): After a click on `Schwer`: frame and read-out follow.
- [35-unit-viewer-hover-weapon.png](35-unit-viewer-hover-weapon.png): Weapon row tooltip of the Republic soldier, whose weapon a click changes.
- [36-unit-viewer-weapon-changed.png](36-unit-viewer-weapon-changed.png): After that click: the A280 and its stats.
- [37-unit-viewer-hover-ability.png](37-unit-viewer-hover-ability.png): Ability tooltip: what it does and its key.
- [38-unit-viewer-hover-stats.png](38-unit-viewer-hover-stats.png): Stats tooltip.

## Deploy screen, unit view

- [40-deploy-unit-view-first.png](40-deploy-unit-view-first.png): Deploy screen, unit view, at round start: no wait, the remembered class framed, the yellow button with the seconds to the automatic deployment.
- [41-deploy-unit-view-hover-class.png](41-deploy-unit-view-hover-class.png): Class card tooltip.
- [42-deploy-unit-view-hover-hero-locked.png](42-deploy-unit-view-hover-hero-locked.png): Hero card tooltip while the player cannot pay for it.
- [43-deploy-unit-view-hero-refused.png](43-deploy-unit-view-hero-refused.png): A click on that hero: the line above the button says how many battle points are missing.
- [44-deploy-unit-view-class-changed.png](44-deploy-unit-view-class-changed.png): After a click on `Schwer`: frame and loadout follow.
- [45-deploy-unit-view-hover-spawn-card.png](45-deploy-unit-view-hover-spawn-card.png): The card that switches to the map, with its tooltip.
- [46-deploy-unit-view-hover-button.png](46-deploy-unit-view-hover-button.png): Deploy button tooltip: where and as whom, and what happens without a click.
- [47-deploy-unit-view-hover-close.png](47-deploy-unit-view-hover-close.png): Close cross tooltip: the countdown goes on and the deploy item reopens the menu.

## Deploy screen, map view

- [50-deploy-map-view-first.png](50-deploy-map-view-first.png): Map view at round start: only headquarters is open, starred, with the reason under the map.
- [51-deploy-map-view-hover-locked.png](51-deploy-map-view-hover-locked.png): Tooltip of a locked post.
- [52-deploy-map-view-spawn-refused.png](52-deploy-map-view-spawn-refused.png): A click on it: the reason in red above the button.

## Kill cam and the deploy screen after a death

- [60-killcam-deploy-screen-open.png](60-killcam-deploy-screen-open.png): After a death by a droid: the map view over the kill cam, the wait on the button (`Einsetzen in 25 s`, stretched by the rig).
- [61-killcam-menu-closed.png](61-killcam-menu-closed.png): Menu closed: the camera outside the killer, the action bar naming the killer and the key that reopens the menu.
- [62-killcam-menu-closed-later.png](62-killcam-menu-closed-later.png): Seventy ticks later the hint is still there.
- [63-deploy-map-view-wait.png](63-deploy-map-view-wait.png): Sneak reopened the menu: the wait counts on, the star stands on an own post with its reason.
- [64-deploy-map-view-hover-unit-card.png](64-deploy-map-view-hover-unit-card.png): The card that switches to the units, with its tooltip.
- [65-deploy-unit-view-with-points.png](65-deploy-unit-view-with-points.png): Unit view after a death with 650 battle points: the hero and elite prices turn gold and lose their padlocks.
- [66-deploy-unit-view-hover-hero-open.png](66-deploy-unit-view-hover-hero-open.png): Hero tooltip once the player can pay.
- [67-deploy-unit-view-hero-picked.png](67-deploy-unit-view-hero-picked.png): Hero picked: framed, loadout and cost at the left, the cost in the line above the button.
- [68-deploy-unit-view-hero-hover-button.png](68-deploy-unit-view-hero-hover-button.png): Button tooltip with a hero picked: the click confirms the cost.
- [69-deploy-map-view-hero-picked.png](69-deploy-map-view-hero-picked.png): Map view with the hero picked: the unit card shows him and his price.
- [70-deploy-map-view-hero-hover-spawn.png](70-deploy-map-view-hero-hover-spawn.png): Tooltip of the starred spawn: reason, seconds, click and cost.
- [71-deploy-map-view-confirmed.png](71-deploy-map-view-confirmed.png): Spawn confirmed: green frame, the list's mark, and `Einsatz in 15 s` on the button.
- [72-deploy-map-view-auto-timer.png](72-deploy-map-view-auto-timer.png): Wait over, nothing confirmed: `Jetzt einsetzen · auto in ..`, and `Empfohlen: Posten C wird angegriffen`.
- [73-deploy-unit-view-auto-timer.png](73-deploy-unit-view-auto-timer.png): The same moment in the unit view.
- [74-overview-menu-closed.png](74-overview-menu-closed.png): A death without a killer, menu closed over the overview: the action bar says when and how to reopen it.

## Landings

- [80-landing-craft-fade.png](80-landing-craft-fade.png): Craft landing on Sturmwerft, mid-fade, inside the gunship.
- [81-landing-craft-ride.png](81-landing-craft-ride.png): The ride: `Landeanflug · die Türen öffnen sich gleich`.
- [82-landing-craft-set-down.png](82-landing-craft-set-down.png): Set down at headquarters: `Los!`, the spawn's name and the opening chat lines.
- [83-landing-drop-fade.png](83-landing-drop-fade.png): Drop, mid-fade.
- [84-landing-drop-hover.png](84-landing-drop-hover.png): Drop: the craft hovers over the post with its doors open.
- [85-landing-drop-landed.png](85-landing-drop-landed.png): Dropped onto the post.
- [86-landing-arrival-fade.png](86-landing-arrival-fade.png): Arrival on Tessar, whose roofed headquarters has no room for a craft: mid-fade.
- [87-landing-arrival-landed.png](87-landing-arrival-landed.png): Arrived.
- [88-field-as-hero.png](88-field-as-hero.png): On the field as the hero paid for above.
