# Easter eggs and lobby activities

Player text lives in each plugin's `messages.yml`.

## Small surprises in everyday actions

| Plugin | Where to find the detail |
|---|---|
| BlockcraftAPI | `/coins` adds a line at balances of 42, 64, 404, 1337, and 9001. Returning from AFK rotates the greeting and keeps the minutes away. |
| BlockcraftCore | Hover over a chat name at displayed level 42, 64, or 100. `/food` rotates its confirmation. |
| Lobby | The villager has more browsing lines and replies to being hit. Fishing can retrieve a 42-coin receipt, an expired coupon, patch notes, and other junk. Collecting a normal chicken egg gives private feedback. |
| Duell | Draw announcements and rematch requests rotate their lines. |
| EmeraldRush | Purchases rotate the receipt. Spending the last Emerald gets an exact-change reply. |
| QuickSG | Consuming the full-food item rotates the hunger confirmation. |
| ReportsMenu | An empty report list rotates its staff-only confirmation. |
| StatusSigns | A joinable group with zero players shows `Klick: Erster!` (`sign.first`). |
| BlockcraftSystem | `/ping` rotates its reply. Sending a message or party invitation to yourself gets a different refusal. A blocked command with lines under `blocked-replies`, such as `/pl` or `/version`, answers with one of them. |

A message that is a YAML list rotates: `Messages.pick` selects one line each time. A single line fixes the wording, and
an empty list renders empty text. The numbered keys under `coins.asides` and `chat.level-asides` choose which balances
and levels get an extra line; an empty string hides one. These details grant no coins, XP, unlocks or gameplay
advantages.

## Round curiosity

Each round tracks the longest arrow hit, jumps, time at half a heart, rod hits, and Emeralds earned from mining. The
summary shows at most one fact, the one with the largest ratio to its threshold in BlockcraftAPI's `curiosities`. A
threshold of zero or less disables a category. Only players still online and not vanished at the end can be named.

## Moment achievements

Each moment adds a recap line from BlockcraftAPI's `moments.<name>` and grants its achievement once through
`bc_unlocks`.

| Moment | Condition | Default XP |
|---|---|---|
| Dagobert | Win EmeraldRush with at least `moments.dagobert-emeralds` (100) Emeralds and none spent. | 100 |
| Minimalist | Win EmeraldRush without completing a purchase in the round shop, including a free purchase. | 100 |
| Pazifist | Win QuickSG with zero kills in the round. | 100 |
| Makellos | Win a combat duel without taking any non-cancelled damage during the match. | 100 |
| Trittsicher | Reach the SuperJump goal without a water or lava reset. Winning by timeout does not count. | 100 |
| Nachteule | Finish a round between 03:00 and 04:00 in the network calendar zone (`moments.night-owl`). | 50 |

## Mirror duels

Two draws in a row between the same two players unlock `[SPIEGEL]` for both. A decisive result between them starts the
count again; duels against others in between do not. Duell keeps the pairs in `bc_duel_pairs`. Later encounters give
each duellist a private greeting. The tag is available in Extras without Premium.

## Death messages and kill credit

QuickSG, EmeraldRush, and combat duels use the shared `death-lines` message pools, which tell apart the kind of death
and the weapon. Environmental deaths name the last attacker within `death-lines.credit-seconds` (10). A newer hit
replaces the attacker, and a death consumes the credit. A fishing rod pull counts as an attack.

## Network and games

| Feature | Behavior |
|---|---|
| Welcome committee | A first join opens a 60-second greeting window in the proxy's `welcome.groups`. Each greeter earns 10 coins for up to five newcomers per day, and ten greetings unlock the achievement. |
| Erzfeind | An opponent with at least three more kills against you can become your nemesis. Defeating them adds a revenge title, achievement and recap entry. |
| F pays respects | A chat message of only `F` within ten seconds after a death counts toward one summary. |
| Report suggestion | A recently killed player who writes a configured accusation gets a private button opening `/report` for the killer. |
| Close-call wins | Winning with half a heart or less unlocks `Haarscharf`. QuickSG also rewards an unarmored win and a Starter-kit kill against a Diamond-kit player. |
| Duel rematch | Both duelists get a rematch button. Accepting within `rematch.window-seconds` reserves two seats in a duel. |
| Personal anniversary | A verified first-join anniversary adds a welcome message, a friend notification, and the birthday cake gadget. Imported `bc_players.first_seen` values do not count as verified. |
| OG tag | Accounts already present in `VCOINS`, `qsg_stats`, `em_stats`, or `duell_stats` at the snapshot keep the tag. New accounts never get it. |
| Personal server list | Players can enable a greeting using their last login address. Friend counts also need the proxy's `server-list.show-friends: true`. |

The proxy owns `welcome.enabled`, `welcome.groups` and the greeting window. BlockcraftCore owns the greeting words,
coins, daily cap and achievement threshold. BlockcraftAPI owns `nemesis`, `respect`, `hacker` and the achievement
catalog.

## Shooting stars

Between 22:00 and 02:00 in the network calendar zone, a rare particle trail crosses the lobby sky. A chat message
starting with one of `wish-prefixes` in the next 15 seconds finds `Sternschnuppe`, a bonus secret. The wish is removed
from every audience, the console included, and never stored. Lobby's `shooting-stars` section sets the hours, odds,
cooldown and wish window.

## Herobrine

Between 22:00 and 04:00, each one-minute check has a one-in-120 chance that Herobrine stands about 32 blocks ahead of
one active player, visible only to them. He vanishes after 30 seconds, when the player leaves, or when they come within
16 blocks; the last finds `Herobrine`, a bonus secret. After an appearance he stays away for an hour. Lobby's
`herobrine` section sets all of this.

## The castle dungeon

The ladder next to the `Burgkerker!` sign leads into the dungeon, where a prisoner stands at the map's `prisoner` spot
(`/lobbyset prisoner`). Right-clicking or hitting him gets one of his complaints.

## Sleeping players

After ten AFK minutes a floating label appears. It adds `Bitte nicht wecken` after 20 minutes and the hours asleep after
one hour (`activities.sleep-after-seconds`, `sleep-warning-seconds`, `sleep-duration-hours`). Hitting a sleeping player
records a poke without damage or knockback. On return the sleeper reads who poked them most and how often.

## Lobby discoveries

The secrets menu shows progress and unlocks riddles after enough discoveries. Each secret pays once, and the first
finder gets a network announcement. Finding all sign, Konami-code and pond discoveries unlocks `[ENTDECKER]`; the
golden egg, the shooting star and Herobrine are bonus discoveries.

- **Places.** Walking within `activities.place-radius` of the princess tower, the castle dungeon, the spring, the
  hanging-out spot or the old beta server finds each.
- **The cake.** Clicking the cake next to "Gute Nacht!" finds `Der Kuchen`.
- **The fourth eye.** Three end portal frames hold an eye each, and clicking one takes it. With all three, the empty
  frame in the hut lights up, finds `Das vierte Auge` and carries the player to the beta-server platform.
- **Konami code.** Press `W W S S A D A D Shift Space`, releasing each key between presses, with no gap over three
  seconds. It finds `Retro` and unlocks `[1UP]`.
- **The pond.** Near the pond, an empty fourth hotbar slot gets a fishing rod. A golden carp, one in 500 catches, is a
  permanent secret.
- **The chicken.** The chicken pet lays an owner-only egg every 180 seconds. One in 200 is golden and unlocks a secret.

The spots are `secret-<name>`, `cake`, `eye-1` to `eye-3`, `eye-frame` and `eye-arrival` in the map's
`activities.yml`; `/lobbyset` sets each, the block spots by looking at the block. Timings and odds live under Lobby's
`activities`.

## Configure the lobby map

`/lobbyset` requires `blockcraft.lobby.setspawn`. It saves your current position to the active map's
`blockcraft/Lobby/activities.yml` and builds nothing. Map-specific overrides for the plugin's `activities` settings
live in `blockcraft/Lobby/activity-settings.yml`.

1. Build a fishable pond and run `/lobbyset pond` at its center. The default radius is 20 blocks.
2. Build a parkour course with start, checkpoint, and finish pressure plates. Stand on each plate and run
   `/lobbyset parkour-start`, `/lobbyset checkpoint-1` through `/lobbyset checkpoint-7`, and
   `/lobbyset parkour-finish`. Set `activities.parkour-checkpoints` for a course with another number of checkpoints,
   zero included.
3. Run `/setspawn jump` at the navigator's arrival point and `/lobbyset parkour-top` where the top-ten display belongs.
   Look at the optional finish sign and run `/lobbyset parkour-finish-sign`.
4. Register Easter hiding places with `/lobbyset egg-1` through `/lobbyset egg-20`, at least as many as
   `activities.easter-eggs` (10).
5. Run `/lobbyset check`, which also works from the console and reports missing or broken spots. It does not check
   that jumps are reachable or the pond is fishable.
6. Run `/map save` when the server uses a world template, or the next restart discards these positions. See the
   [map workflow](README.md#maps).

`/setprop <name>` (permission `blockcraft.lobby.setholo`) places a set piece where staff stand: the trophy at spawn,
and one piece per game named `npc-<area>`, for `skywars`, `ttt`, `bedwars`, `endergames`, `duell`, `rush`, `mlgrush`,
`zombies`, `cores` and `qsg`. Stand next to or behind the game's figure, so the piece does not hide it. Each piece is a
group of displays from `props` in the lobby's `config.yml`, spawned at every start, and its spot is kept in the map's
`props.yml`.

The parkour course needs every checkpoint in order. Falling more than four blocks below the last checkpoint returns the
player there. Times and falls persist in `bc_parkour`, and one hundred falls unlock `Ausdauer`. Flying, gliding,
riding, or teleporting cancels a run. The first completion grants "Im Ziel" and 100 XP. Signs can only be edited while
`/build` is enabled.

## CookieClicker

Open CookieClicker from the lobby's Extras menu or with `/cookies`. Clicking the cookie earns cookies, which buy only
oven upgrades and are separate from network coins. There is no passive production. Lobby's `cookies` section sets the
upgrades, balance cap, click rate and save interval. Progress is saved in `bc_lobby_cookies`, so a crash can lose the
clicks since the last save.

## Lobby figures, notes and quests

These spots are optional, and a feature without its spot does not appear. Run `/lobbyset` where you stand for a
figure, or while looking at a block for an item lying on it.

- **Game figures:** `/lobbyset npc-<area>` for `qsg`, `rush`, `duell`, `bedwars`, `mlgrush`, `zombies`, `cores`,
  `endergames`, `ttt` and `skywars`, in front of each area. The figure holds the game's item, a card above it shows the
  game's state and players, and a click joins it. `game-npcs.skins` names whose skin each wears. The area's
  `/setspawn` warp stays where players arrive.
- **Podiums:** `/lobbyset podium-<board>` for any board of `leaderboards.holograms`. The board's first place stands
  there in their own skin. Within `leaderboards.own-radius` a line only you see shows your own place.
- **Lore notes:** `/lobbyset note-<key>` for each of `lore-notes.notes`. A click opens the note as a book, and the
  first read pays `lore-notes.reward` coins and adds it to the secrets menu.
- **Boards:** `/lobbyset board-changelog` and `/lobbyset board-rules` at spawn. The changelog also prints once for
  every returning player after `notice-boards.changelog-version` changes; the rules board runs the proxy's
  `notice-boards.rules-command`.
- **Quest givers:** `/lobbyset quest-<key>` for each of `quests`. Talking prints the giver's lines and the task's
  progress; a finished one adds a button that pays its reward once. A boss bar of news (`news`) rotates over the lobby.

## Friendship anniversaries

The lobby menu shows how many days each friendship has lasted, from `bc_friends.created_at`. On the yearly date each
friend gets one private notice; February 29 falls on February 28 in other years. A proxy restart on the day can repeat
a notice once.

## Calendar

The `calendar` lives in `common`'s `network.yml` (README, "Config and messages"). The default zone is `Europe/Berlin`. Set
`calendar.founded` to the opening date as a quoted `"yyyy-MM-dd"` value to enable the network birthday.

| Occasion | Behavior |
|---|---|
| Easter | From two days before Easter Sunday through seven days after, egg displays appear in the lobby at a yearly draw of the hiding places. Finding all of them grants `[OSTERHASE]`. |
| Halloween | October 17 through 31. Glowing pumpkins sit at a yearly draw of the same hiding places; finding all grants `[KÜRBIS]`. Writing `Süßes oder Saures` in lobby chat gives five coins or a trick, once per day (configurable under `activities`). A witch, bats and a ghost appear (see Seasonal scenes). |
| Winter | December 1 through the last day of February. Real snow covers the configured outdoor areas, and figures hold a snowball fight (see Seasonal scenes). |
| Advent | December 1 through 24. The profile holds a calendar whose door pays 25 coins once a day. Door 24 also unlocks the snow trail. |
| Christmas | December 24 through 26. The Weihnachtsmann stands at `/lobbyset santa` and gives each account `activities.christmas-coins` once per year. Every ten minutes his sleigh flies over a lobby player and drops presents; each player catches one per flight for 15 coins. Lobby's `sleigh` section sets the timing, and staff send it with `/schlitten`. |
| New Year | On December 31, a boss bar counts down the last ten seconds, and the lobby's firework positions launch at midnight. Joining during January grants that year's tag. |
| Network birthday | The proxy's MOTD counts the years. Lobby players get a cake hat for the day, and the lobby's `seasons.birthday` theme decorates the grass with cakes and candles. |
| OG | No date; staff switch it on with `/event og`. The BedWars map vote offers the old server's maps (`era: og`). |
| 4 May | Every Sternenfront round that starts on the day greets the players, multiplies its coins and opens with fireworks (see Sternenfront). Staff switch it on with `/event may-the-fourth`. |

The `halloween` and `winter` windows can be moved in the same `calendar` section.

Staff with `blockcraft.system.event` switch occasions network-wide on the proxy. `/event` shows what is active,
`/event christmas winter` forces exactly those, `/event none` turns all off, and `/event auto` hands back to the date.
The choice is the `occasions` row in `bc_settings`, so it survives restarts. The Advent door, the birthday's age and the
January tag stay on the date. While an occasion is active, the server list's second line shows its line from
`motd.season`.

The main lobby and shared waiting island use map-owned `seasons.yml` files for real block changes: snow, ice on the
`freeze` boxes, and Advent and Christmas decorations. The service restores the original blocks when the occasion ends
and around `/map save`, and keeps a builder's later edit. The adjacent `furniture.yml` files choose seasonal Nexo
variants ([furniture setup](nexo/README.md)). Lobby's `seasons` section adds cosmetic Halloween and birthday block
swaps that exist only in player packets.

## Seasonal scenes

Lobby's `SeasonalScenes` stands up staged scenes while their occasion lasts and saves nothing into the map. In winter
the figures at `snowfight-a-<n>` and `snowfight-b-<n>` throw snowballs at each other, and throw back at a player who
hits one. At Halloween a witch at `halloween-witch` stirs her cauldron, bats circle `halloween-bats`, and a ghost drifts
along `halloween-ghost-1` to `-5`. `/lobbyset` moves every spot, and the timing lives in Lobby's `scenes` section.

## Living lobby

The windmills' sails are props that turn (`windmill` and `windmill-large` in `props.yml`). Every
`flights.interval-seconds` an airship or a flock of birds crosses the sky while someone is about; staff send one with
`/ueberflug <model>`. The map's `ambient-<effect>-<n>` spots show small effects (Lobby's `ambient` section).

## Wurfschlacht

During winter, Halloween and Easter (`throw-fight.during` in Lobby's and Duell's config), everyone in the lobby holds
the season's throwable in the fourth slot: snowballs, pumpkins or eggs that never run out and only push. Duell offers
the mode Wurfschlacht while the season lasts: Sumo's ring and points, with throws instead of fists. The shared code is
`ThrowFight` in BlockcraftAPI.

Winter also lets snow fall within the season's `snowfall-radius` of the spawn, on the lobby and the shared waiting
island. The original biomes return when the season ends and before every `/map save`.

Earned tags, the snow trail, and the birthday gadget are available through Extras without Premium.

## Sternenfront

Wrack von Tessar hides its secrets in the Sternenfront template, so their spots are data in
`worlds/sternenfront/blockcraft/Sternenfront/arena.yml` (y 64 is the basin floor). Each is one row in `bc_unlocks`
under `sternenfront.`. The first find pays `secrets.coins` (50), and only deployed players find anything.

| Secret | Key | Where and how |
|---|---|---|
| Kyber crystals | `kyber.1` to `kyber.5` | Five small glowing crystals: (1) at the end of the cruiser's bow corridor, past the second bulkhead (4.5 65 -24.5); (2) in a dark slot in the back wall of the temple hall, west of the altar (-4.5 68 -68.5); (3) on the sand drift against the cantina's south-western wall (-40.5 66 50.5); (4) under the eastern pressure tank in the Raffinerie (11.5 65 -33.2); (5) on a ledge in the north-eastern cliff that only a jump pack reaches (66.5 69 -53.5). Walking into one finds it. All five also unlock `sternenfront.saber.white`, the white lightsaber. |
| Brummi | `brummi` | A power droid waddles round the south-east market stall of the Basar (2.5 to 8.5, z 47.5 to 53.5). The `secrets.brummi.hits` (3) hit from one player in a round sends it off and finds the secret. |
| Sand beast | `sand_beast` | The flat top of the dune south-east of the Basar (53.5 68 47.5, radius 3.5), marked by a rib. Standing still on it for `still-seconds` (10) makes the beast's head rise and bite. Nobody is hurt. |
| Music box | `cantina` | The jukebox against the cantina's south wall (-36 65 53). A right click on foot plays a swing tune to everyone within 24 blocks and finds the secret. |
| Kessel-Lauf | `kessel` | A slot in the southern cliff behind the cantina, entered at (-24 65 58). Run west from the start arch through two checkpoint arches to the finish, across a gap only a jump pack clears. A finish under `par-seconds` (10) finds the secret. Best times are in `bc_sternenfront_kessel`, and the five fastest stand on the board at the start. |
| Shipyard receiver | `receiver` | A hidden block at `secrets.receiver`. A right click on foot plays a transmission and the cantina tune within 24 blocks. |
| Crane inspection | `inspection` | A course of gates over a pit (`secrets.inspection-course`). Cross every gate on foot within `limit-seconds` (90) without falling below `pit-y`. The first finish pays once, and its board resets with the round. |

On 4 May (`/event may-the-fourth`), every round's start greets everyone, multiplies every coin the round pays by
`secrets.may-the-fourth.coin-factor` (2) through `RoundSummary.coinFactor`, and fires fireworks over the headquarters and
posts.

## Testing

The build checks message keys and covers the calendar, Konami input, parkour, rematches, blocked commands, kill credit,
curiosities, sleep pokes, friendship age, achievements and wish cancellation. The database tests cover join numbers,
greeting caps, reward claims, the OG snapshot and duel pairs.

In a client, lower the odds and thresholds in a local config to reach rare events, and use `/event <occasion>` for the
seasons. Two accounts cover the welcome window, `F`, rematches, mirror duels and pokes. A shooting-star wish must not
reach another client, the console or the moderation log. The [performance capture workflow](dev/performance/README.md)
compares tick time and frame times.
