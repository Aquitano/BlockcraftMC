# Playtest Außenposten

Use a local Zombies server with the bundled arena and a disposable database.
Join through Velocity with `/play zombies`. Run `/setup check` before starting.
Keep the normal 30-wave settings for a balance playtest.

For a short mechanics check, stop the local server and change its Zombies `config.yml`:

```yaml
countdown:
  intermission: 5
waves:
  total: 3
  boss-every: 3
```

Change only these keys in the existing file. Keep the other countdown and wave settings.
Restore the defaults before a balance playtest.
A short round checks transitions and the boss. It does not establish the balance of a full match.

## Arena route

The courtyard starts open. Copper doors connect it to four wings.
Coordinates below are relative to `origin`, which defaults to world `(0, 96, 0)`.

| Area | Door price | Station position | What to check |
| --- | ---: | --- | --- |
| Courtyard | Open | Armory `(-4, 0, 12)` | The four guns it sells turn above it. Buy every gun, replace a held gun, buy ammo, and refuse duplicate purchases. |
| Courtyard | Open | Armor `(4, 0, 12)` | Buy iron armor, then diamond armor. Refuse a third upgrade. |
| East depot | 500 | Mystery box `(36, 0, -10)` | A gun rises from the chest, changes ever slower and stops on one the player does not own. Take it by clicking the chest or the gun; another player's click and a second purchase are refused. Wait out the timeout once: the gun sinks back without a refund. Check the two-weapon limit. |
| North workshop | 750 | Upgrade `(10, 0, -36)` | Refuse upgrades before power. After power, improve damage and refill the selected gun once. |
| South generator room | 1,000 | Power `(-10, 0, 36)` | Turn on power for the whole team. Refuse a second payment. |
| West clinic | 750 | Perks `(-36, 0, 10)` | Refuse purchases before power. Check extra hearts, faster reload, faster revive, and slowing bullets. |
| West clinic | 750 | Team revive `(-36, 0, -10)` | After power, recover both downed and bled-out teammates. Refuse payment when nobody needs help. |

Open each wing and walk to its stations. Check that the floating labels identify the door price and station.
Each bought door rolls up row by row. Turning on the power lights the bulbs outward from the generator, including the jeep's headlights.
Read the five notes: one in the radio shelter and one in each wing.
The first read of each note pays coins and counts toward five. Each read prints the note in chat, and reading one
again only prints it. Read one mid-wave: shooting and switching weapons keep working.
Try a purchase with too little gold, then move away with a shop open and try again.
Neither attempt should spend gold or grant an item.

## Barricades and combat

1. Defend the four courtyard windows. Enemies must spawn inside the enclosed rooms, approach the boards, and walk through after breaking them. They must not teleport into the courtyard.
2. Open all wings. Approach each broken barricade. Players must remain outside the spawn rooms.
3. Defend each wing's outer window. Check all eight breach locations across the map.
4. Sneak at a broken window without nearby enemies. Check that all four boards return and repair gold stops at the per-wave limit.
   Break all boards of one window, then walk, sprint and jump into the opening: it stops you as a wall does, with no
   pull back, while enemies still climb through. Shoot and click into it and try again; repair one board and let it be
   broken again; run `/map save`: each time the opening stays solid and the boards that stand show. After the round, in
   the lobby world, nothing is left of it.
5. Approach the window with an enemy nearby. Repair must stop. Leave one repaired board and confirm that an arriving enemy breaks it.
6. Fire every gun at body and head height. Check wall obstruction, spread, range, cooldown, empty magazines, and finite reserves.
   Each hit puts white corners round the crosshair with a ding, a headshot orange ones with a diamond above and a high
   pling, a kill thick red ones with a thump. One shotgun blast or flame rings once however many it strikes, a burning
   enemy marks nothing, and a title such as a wave clear keeps its subtitle under the mark. Without the pack only the
   sounds play and no box appears on the crosshair.
7. Start a reload, then buy ammo or an upgrade. Check that the pending reload does not change the refill later.
8. Use the knife and collect each powerup. Check team-wide ammo, double gold, and instant kills.
9. Take damage at full food. Health must stay unchanged for five seconds, then recover through the mode's regeneration.
10. Let an Inferno attack or Exploder explosion defeat the last fighter on the final wave. The result must remain a loss without clear rewards or another wave.
11. Use the courtyard features and each wing's cover (racks, jeep, generator, operating room) to break line of sight. Check that enemies can still follow both routes around the cover.
12. Listen at the start of each wave for the horn, and during intermissions for groans behind the boards. A wave clear shows a title.
13. Reach wave 7. It sends only black hellhounds under its own title. Get slowed by a Giftzombie from wave 12 on.
14. When three enemies remain in a wave, check that they speed up, and that a wave with nobody alive spawns its next enemy at once.
15. Let an Exploder come within four blocks. It hisses, glows, smokes and rushes for 1.5 seconds. Shoot one before it goes off and nothing explodes; let another go off and the blast hurts less at its edge and throws you back. A wave drops at most two powerups.
16. Fight the Inferno on wave 10, alone with the pistol and one bought gun; `/zdebug wave 10` gets there, and
    `/zdebug boss inferno` calls it on any wave. `/zdebug boss move <move>` plays each attack below on demand,
    `/zdebug boss phase 2` skips to half health, and `/zdebug god` keeps you up while you watch. A red bar names it.
    Before each attack its zone shows on the floor in orange dust while a blaze's hiss rises: a circle where it will
    land after a leap, a cone for its breath, a lane for its charge, a ring around it for its stomp and a circle where
    its fireball will burst. Each zone fills just as the attack lands. Step out of each in time and take nothing; jump
    as the stomp's ring of flame reaches you and it passes beneath. Shoot a fireball in flight and it pops. Sidestep a
    charge into a wall and it stands dazed. After each attack, and while dazed, a light pulses up from its back with a
    high chime, and a low chime marks its closing: hits from behind in between crack with a crit, draw a teal diamond
    round the crosshair and deal far more, and the first one explains this in chat. Between attacks it
    circles you and never bites. Its stance wears down: `/zdebug boss stance 0` makes it collapse once its attack is
    over, and a knife stab into its back then is a riposte. Below half health it roars, throwing you back, takes no
    damage for a moment, turns its bar purple, attacks faster, sometimes twice in a row, and its leaps and fireballs leave
    burning ground. Grenades and instant kills leave its health alone. Stand on a perch two or more blocks up that it
    cannot climb: within about three seconds of gaining no ground it leaps onto the floor beside you or throws a
    fireball, whatever the distance.

## Special enemies

Each kind joins the mix at its `first-wave`. To meet one early, set its `first-wave: 1` and a high `weight` in `enemies`.

1. Kriecher (wave 8): half-size zombies come through one window in threes. They are fast and hard to hit, and each counts once in the wave's enemy count.
2. Schildträger (wave 11): it carries a black shield with a white band in its off hand. Shots from the front deal a quarter of their damage with the shield-block sound. A teammate shooting from its side or back deals full damage, and so does a headshot from the front, without the block sound.
3. Frost-Zombie (wave 13): standing within three blocks slows you and ices the screen edges. A hit adds more frost and ice shards. Stay in its aura until the overlay is strong. You never take freeze damage, and health only drops from its hits.
4. Brandstifter (wave 15): it holds a bottle and throws nothing from behind the boards. Inside, it backs away when you close in. About every five seconds it lobs a Molotov at you. The ground burns for four seconds and hurts you each second while you stand in the flames. Step out and the damage stops.
5. Elektro-Zombie (wave 18): within ten blocks, a crackling spark line runs from its head to you about every four seconds. Stand with two teammates within four blocks of each other. The zap jumps to both, weaker each time. Spread out and it hits only one of you.
6. Brüter (wave 21): a large, slow zombie. When it dies, four Kriecher burst out where it stood. The wave bar and sidebar count them, and the wave clears only after they die. Kill one outside its window and its brood still has to break in.
7. Schattenläufer (wave 23): a black zombie that stands still and silent while you look at it. Turn away and it rushes you. Losing sight of it behind cover also lets it move. Check that a frozen one still drops when shot off a ledge.
8. During a blood moon the special kinds also run faster. A bounty can mark any of them, including a breeder's crawlers.

## Wave events

To force one event, run `/zdebug event <event>` during a wave; `/zdebug power` and `/zdebug doors` meet the outage's
and the fog's conditions. To have the waves roll only one, set `events.from-wave: 1`, `events.chance: 1` and every other
event's `weight: 0`.
Each event shows a title with a sound and a chat line, and its name and goal appear in the sidebar under EREIGNIS until it ends.

1. Blutmond: the wave starts with a red title and a deeper horn instead of the normal one. The sky turns to midnight, red dust drifts around the fighters and the enemies, and the enemies move visibly faster. Each kill pays double gold. When the wave ends, the sky returns to dusk.
2. Stromausfall: buy the power first; the event never comes without it. Mid-wave the bulbs go out from the generator outward and everyone sees darkness briefly. Perks, upgrade and team revive refuse with the outage notice. Sneak beside the generator: the action bar counts to 100 %, moving away resets it, and the fixer gets gold when the lights come back. Let a second outage run to the end of the wave and the power must return by itself.
3. Kopfgeld: one enemy glows with a gold name tag. Kill it and the team reads who earned the bonus. Let another bounty run out and it expires with a chat line; a bounty exploder that blows itself up pays nobody.
4. Giftnebel: open a second room first; the event never comes with only the courtyard open. A warning names the room you stand in and thin gas rises. After five seconds the room fills: staying inside poisons, slows and hurts you, and the hits can down you and be revived as usual. Step into another room and the hits stop.
5. Boss and hound waves never get an event, and no wave gets two. Lose the round or stop the server during each event: the sky, the lights after a restart, and the enemy names must be back to normal.

## Kammer 7 on Silo 7

Play Silo 7 (`/forcemap silo7`). For a short check, `/zdebug` reaches each step: `power` for step 2, `quest parts`
for step 4, `quest repair` for step 5, `quest board` for the waiting lift in step 5, `quest ride` for step 6 and
`quest breakout` for step 7 at once. Each plays the steps before it, so check the chat lines they print as well, and
`quest status` shows the platform's count, the ride's arrival and whether the stairs and the tunnel came down.
`boss phase 2` and `boss phase 3` reach step 9's phases, `boss move <move>` plays one attack, and `boss kill` gives
step 10. The lift checklist and the Exemplar 7 checklist below go into detail. `gold <amount>` stands in for a raised
`gold.start`. Step 3's walk to a part and step 4's sneak at the post still need playing once.

1. On Außenposten, buy the power: no recording plays and the sidebar shows no KAMMER 7.
2. On Silo 7, buy the power. Dr. Winter's recording plays as three short chat lines with a radio sound, and the sidebar
   shows KAMMER 7 with the parts at 0/3. Three items float and turn, glowing, over three lecterns in three different side
   rooms, never in the yard or the silo. A second run puts them elsewhere.
3. Walk up to one. It vanishes for the whole team with a sound, chat names who found it and the count rises. Clicking
   the lift's lever post in the workshop before all three are found names the parts it needs.
4. With all three, Dr. Winter asks for them at the lever beside the lift, and the lever and its post glow gold through
   walls under a slow column of sparks; walk into the workshop and find it from the lift. Sneak beside the post. The
   action bar counts to 100 % as at the generator, and letting go resets it. During a power outage it shows that the
   power is out and waits. At 100 % chat names who repaired the lift, and the glow and the sparks are gone.
5. Click the post or sneak again. Chat names who called the lift and that it waits for everyone, and the sidebar shows
   the platform's count. With every fighter on the grate an alarm sounds, the descent recording plays, and a bell rings
   each second of a five-second countdown.
6. The lift jolts and creaks at the top for two seconds, sparks flying from the grate's corners, then glides down with
   everyone on the platform in three and lands with a crash. Chat reports Generator B's failure.
7. Halfway down the striped wall bursts: the title shows Kammer 7, and Exemplar 7 charges across the silo into the east
   gallery stairs, which come down with the south ones. Its roar follows. Its hint explains the core on its back.
8. At the bottom everyone stands at the lift's foot. Walk out of the tunnel onto the floor: behind you it caves in.
9. Fight it with the team. Its health bar is the same whatever the wave; two fighters face 1.35 times a lone fighter's
   health, and on Albtraum a tenth more, while it hits harder, winds up sooner and circles for less between strings.
   It fights in strings of attacks and circles between them; after three strings in a row it hops back.
   At 70 % and 35 % it roars for three seconds, takes no damage, throws everyone back, heals every fighter by a quarter,
   shows a title and recolours its bar; at 35 % cracks run across the floor. It never enters the lift tunnel's rubble or
   a window's tunnel, and near a wall most of its body stays out of the stone. Left standing in one spot, it returns to
   the middle of the silo.
10. Kill it. A title shows that it is dead, nobody takes damage, and five seconds later the run ends as a win with the
    usual rewards. The console's round line names the outcome `quest`, followed by `, debug` after any `/zdebug`. The
    first kill per player shows a secret title and pays 150 coins; a second kill on another run pays nothing more.
11. Let the team wipe during the fight: the round is an ordinary loss.

### The lift and the closed arena

Two players make most of this checkable; `/zdebug god` keeps one up while the other tests being downed.

1. Boarding: call the lift with one player on the grate and one off it. That player's action bar and the sidebar show
   1/2 on the platform. With both on it the countdown runs; step off during it: a low note, everyone reads that the
   departure was called off, and the count waits again. Step back on: the full five seconds start afresh.
2. A downed fighter: let one be downed beside the shaft. The other's count reads 1/1 and the lift leaves without the
   downed one, who stays on top. Next run, let one be downed on the grate: they ride down lying, and at the bottom
   they lie at the lift's foot with their marker, and a teammate revives them there.
3. Leaving: quit during the countdown with the others aboard, and it goes on for them. Quit during the ride: the others
   ride on, and nothing is left hanging in the shaft.
4. Board once during an intermission and once during a wave. From the departure the timer bar stands still, enemies
   already in the arena are gone by the breakout, nothing spawns, and an intermission does not turn into the next wave
   while Exemplar 7 lives. Burrowers and pending events do not strike into the fight.
5. The ride: the grate vanishes under the riders and a copy of it, the heavy core and the chain jolts at the top, then
   sinks smoothly in one glide, the chain feeding down from the beam above. Chains rattle, the winch grinds and the
   frame creaks now and then. Sneaking does not get anyone off. With GrimAC on, a ride flags no BadPacketsN. Enemies left on top do not fall into the shaft. At the bottom nobody stands inside a corner post,
   the grate and hoist are back on top, and no copy or seat is left in the shaft.
6. The breakout during the ride: the wall's burst, the title and the recording reach the riders. The charge's crash and
   the stairs coming down over two seconds are heard from the shaft; fragments fall without leaving blocks, and dust
   still hangs over the fallen stairs when the riders walk out. Chat says the stairs came down. Nobody on the floor can
   climb back to the gallery. By the time the riders reach the floor, the opening in the striped wall is filled with
   rubble flush with the silo wall, and `quest status` says the chamber is buried. `/zdebug quest breakout` while
   standing in the opening: once Exemplar 7 has charged out you stand in front of the rubble. Walk along the whole
   silo wall, into both window tunnels and up to the tunnel's rubble: nowhere does an invisible wall push you back.
7. The tunnel: walk out together and it caves in with rubble right behind the last one; chat says there is no way back.
   Stay in the tunnel instead: eight seconds after the arrival you stand in front of the rubble as it closes, and a
   downed rider still at the lift's foot is moved there with their marker. Walk out, then straight back in as it
   closes: you stand in front of the rubble again, never inside it. `/zdebug quest ride` with a teammate far
   away: they are brought to the floor as the tunnel closes.
8. Returning players: let a teammate bleed out during the fight. At the 70 % roar (`/zdebug boss phase 2`) they come
   back in front of the tunnel, as does anyone downed, and chat says so. `/zdebug heal` on an out player brings them
   there as well.
9. Restore: break out on the editable main world and run `/map save`: the saved wall, grate, hoist, tunnel and both
   stairs are intact while the live round keeps them broken. End such a round: all of them stand again. End a round
   during the ride: no seat, copy or invisible floor is left, and the grate is back.

Without Exemplar 7's rig it is a large bare zombie; check the clips' timing once the rig is in the pack.

### Exemplar 7, move by move

`/zdebug boss exemplar7` calls it in front of you on any map, `/zdebug god` keeps you up, and `/zdebug boss trace` prints
each of its choices in chat: the move or step, why (picks, gap closer, reads a reload, a follow-up's condition, extra
link), its target and its stance. `/zdebug info` shows its current move and stance. `boss move <move>` plays one move
alone, `boss string <move>` plays it with its links. Each wind-up has its own sound and its zone in green dust, filling
as it nears the strike, and the rig's clip lands its blow with the hit.

1. `boss move knuckle`: a circle ahead, the slam clip, 45 % of your health. Circle around it during the wind-up: it turns
   after you only so fast and stops turning a third of a second before the strike, so a late sidestep dodges. As it
   recovers a light pulses up from its back with a high chime, until a low chime 1.4 s later; hits from behind in
   between crit for four times the damage.
2. `boss move backhand`: a cone, the low left-to-right sweep. Jump as the blade reaches you and it passes beneath, also
   from a step higher or lower than its floor; stand still and it hits once. Run around it as it sweeps: the blade
   follows you only as far as the cone it drew.
3. `boss string double`: slam, then a pound 3 to 9 ticks later. Repeat it and sprint-jump sideways out of the first
   circle: the trace shows `dodged` and the second link is the lunge instead. Walking out of it is no dodge.
4. `boss move lunge` from 5 blocks: it lunges forward and seizes you; you cannot shoot, a teammate's hits worth 1.2 % of
   its health free you and its back opens. Alone it lets go after 1.5 s. Downed or killed, it lets go at once. Behind a
   pillar or in the next room it seizes nobody.
5. `boss move charge` from 10 blocks: a lane, a run along it; sidestep it into a wall and it stands stunned until the
   stagger clip rises, its back open for 3 times the damage. Stand 10 blocks away behind a pillar: it never picks the
   charge on its own (trace).
6. `boss move overhead` several times: the fists stay up for a different time each time, the zone stays nearly full
   while it holds and the smash comes 0.1 s into the release.
7. `boss move feint` right after sprint-jumping clear of a knuckle: it starts exactly like the knuckle, then switches to
   the backhand's cone. Without a dodge in the last 3 s it never picks the feint by itself.
8. `boss move orb` from 10 blocks (a lobbed orb that lands where you are running to; shoot it in flight and it pops) and
   `boss move roar_stomp` (a ring that only throws you back).
9. `boss stance 0`, then let an attack finish: it collapses with the crit clip, its back open. Stab it from behind with
   the knife: a heavy sound and particles, gold corners round a diamond on your crosshair with a bell, chat names you
   and it loses 10 % of its health; a second stab is an ordinary one. It rises after 3 s and `info` shows its stance at
   60 %. `boss stance 0` again at once: it does not collapse for 15 s. Shoot it steadily in the middle of an attack and
   watch the stance in `info` drop slowly; between attacks it drops four times as fast. The shot that wears it out
   marks violet split corners with a shield breaking as it collapses.
10. `boss phase 2`: once its attack is over, the 3-second roar, a title, the purple bar and a quarter of your health
    back. Then `boss string triple` (slam, backhand, then pound if you are close or lunge if you backed off),
    `boss string twin_charge` (a charge, a pivot of at most 90 degrees towards you, a second charge), `boss move flare`
    (stand within 4 blocks or beyond 12 across the floor; it reaches the gallery above it too), `boss move debris` from
    9 blocks (a wide circle at your feet, then three rubble circles around where you stood land 1.5 s later, so one
    step aside is not enough), `boss move leap_slam` (a pound follows if you are still within 4 blocks),
    `boss move brood` (crawlers and runners arrive) and `boss move wave`: it roars, cracks run out across the floor as
    the charge rises, and the ring sweeps the whole silo floor, also the far wall and the window tunnels, its dust in
    sight all the way out and a rumble telling where it comes from. Jump as it reaches you on the screen and it passes
    beneath, also on the barrel or a stair step above the floor; stand still or jump much too early and it takes 40 %.
    Do it from the boss's side of the silo and from the far wall.
11. `boss phase 3`: the floor cracks around it, every string gets one more link (trace: `extra link`), the flare
    follows with the stomp, `boss string wave` sends a second ring about a second after the first has run out, and
    the lunge ends in a throw: you fly 8 blocks and take 30 % as you land. The grip
    hurts only while the grab lasts, not while it winds up the throw. Alone it lets go instead of throwing.
12. Reload a gun within 8 blocks of it, also while it circles you: the trace shows `reads a reload` with a fast attack,
    which starts at once, at most once every 5 s.
13. Stand far from it for more than 2 s: the trace shows `gap closer` with a charge, a lunge or from phase 2 a leaping
    slam.
14. A whole Kammer 7 fight without `/zdebug`, once alone and once with a full team: the trace shows `collapses` two to
    four times, never twice within 18 s.
15. `/zdebug boss reload` after changing a value in the server's config.yml: the next `/zdebug boss exemplar7` fights with
    it, and so does the next round's. A broken value is refused with its path, a file that is no longer YAML (a stray
    tab) with its line, and the running fight carries on.

## Player states and integration

| Setup | Expected behavior |
| --- | --- |
| One player | The countdown starts. Quick Revive saves the player once and consumes the perk. |
| Two to four players | Enemy counts scale with the connected squad at each wave's start. A temporary death does not reduce that count. |
| A downed teammate | Movement stops and health stays at one. Holding sneak nearby with line of sight fills revive progress. Moving away resets it. |
| A teammate bleeds out | The player spectates until the next intermission, loses perks, and retains weapons, armor, and gold. |
| A player joins during combat | The player watches and cannot shoot, buy, collect powerups, or affect the team. |
| A fighter leaves | The player records a loss. The next wave uses the smaller squad. Losing the last fighter ends the round. |
| Staff freezes a fighter | Door purchases and shooting stop. Unfreezing restores those interactions. |
| A clear or team wipe | Rewards, stats, sidebar, recap, and the next round agree on the outcome. The next round on the same server starts on closed doors, intact boards and dark lights. |
| The resource pack has not loaded yet; the proxy kicks whoever declines it | Guns, controls, menus, and navigator entries remain readable. Runners wear orange, tanks iron, exploders a TNT block and the Inferno a carved pumpkin. Shield bearers wear chainmail and their shield, frost zombies light blue with a packed ice block, arsonists soot brown with a honey bottle, electric zombies yellow, breeders a pink chestplate at their large size, shadow walkers black, and crawlers stay bare and small. A Molotov in flight is a honey bottle. |
| The resource pack is applied | Check every weapon in first person, third person, and the hotbar. Runners wear goggles, tanks a riot helmet, exploders dynamite, Giftzombies a gas mask and the Inferno a burning pumpkin. Shield bearers wear a crested great helm, frost zombies an ice crown with icicles, arsonists a beanie and red bandana, electric zombies a copper helmet with a glowing lightning rod, breeders egg sacs, shadow walkers a black hood with glowing eyes, and crawlers red eye clusters with mandibles. A Molotov is a burning bottle in hand and in flight. |

During a local match, run `/map save` after opening a door and breaking a barricade.
The live match must retain those changes. After a restart, the published template must have closed doors and intact boards.
Repeat the save twice in quick succession. The open door must remain usable after both saves.
Use the [local map inspector](../../dev/map-inspector/README.md) to inspect the saved geometry and setup markers.
Check lighting, floating text, weapon models, and combat pacing in a Minecraft client.
