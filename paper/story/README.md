# Story

The core for co-op story games of one to four players, built on [BetonQuest](https://betonquest.org). It is a library
plugin and plays nothing by itself. A story game is a plugin of its own that depends on this one, brings its mission and
starts it with `Story.start`. [`paper/storyexample`](../storyexample/README.md) is the smallest such game.

```sh
./gradlew stagePlugins
VERIFY_GAME=story dev/verify/verify.py up
VERIFY_GAME=story dev/verify/verify.py join
VERIFY_GAME=story dev/verify/verify.py scenario storyjump               # every stage by /story jump, with its state
```

`/start` in the waiting lobby starts the mission, and [`/story`](#debugging) jumps into it anywhere.

## A story game

A game plugin depends on `BlockcraftAPI`, `Story` and `BetonQuest`, calls `Story.start(this, loadout)` in `onEnable`
and `stop()` on what that returns in `onDisable`. Everything else is content:

| Where | What |
| --- | --- |
| `config.yml` | `mission`, `stages` and `cutscenes.scenes`, and any core setting it wants different |
| `messages.yml` | the mission's lines, and any core text it words differently |
| `betonquest/QuestPackages/<mission>` | the quest package, named like `mission.name`, which Gradle stages into `plugins/BetonQuest` |
| `voices.properties`, `soundtrack.properties` | each recording's length in ticks, for the sounds its pack brings |

The game's `config.yml` and `messages.yml` lie on the core's own, which document every key, so a game states only what
is its own.

The core has no weapons, no enemies and no map. `loadout` equips a member at the start of each chapter and after a
rejoin. Anything else a game needs it registers with BetonQuest as its own actions and objectives, which reach the
party through `Story.game()`. The world is peaceful, so a game with enemies sets the difficulty after `Story.start`. A
member who would die stands at the rally point again.

## How it is split

BetonQuest runs the conversations and each player's objectives from the game's quest package. Gradle stages the
packages and BetonQuest's `config.yml` into `plugins/BetonQuest`.

The party's story lives in this plugin as named facts, because BetonQuest keeps state per player. `stage` is where the
party stands and `decision` what it chose; the package may keep any other fact. [`Quests`](src/main/java/me/blockcraft/story/quest/Quests.java)
adds what the package needs. An action marked "party" changes the party's shared state, whichever member runs it:

| Kind | Instruction | Does |
| --- | --- | --- |
| condition | `storyfact <name> <expected>` | compares a fact: `fabrik`, `!=fabrik`, `>=3`, or `*` for "is set" |
| condition | `storystage <stage>`, `storyvoted <topic>` | the current stage, and whether this player has voted |
| party action | `storyfact <name> <value>` | sets a fact; `+1` or `-2` counts, `clear` removes it |
| party action | `storystage <stage>` | moves the party on to a later stage of config.yml's `stages` |
| action | `storyvote <topic> <choice>` | this player's vote; once all have voted, the fact `<topic>` holds the result |
| party action | `storyscene <scene> [then:<actions>]` | plays a cutscene, then runs `then` |
| party action | `storyafter <ticks> <actions>` | runs actions later, unless a jump or the round's end comes first |
| party action | `storymusic`, `storyambience <track\|stop>` | the soundtrack's two channels; a track loops until replaced |
| party action | `storysound <sound> [volume:] [pitch:] [at:]` | one sound for every member |
| party action | `storyend <ending>` | the ending's title, summary and rewards, then the round ends |
| objective | `holdspot <location> <radius> <seconds>` | a spot the party holds together: its time counts while a member stands there, the boss bar shows it, and it completes for every member at once |
| NPC | `blockcraft <id>` | one of the mission's `npcs`, a Mannequin that wears a BetterModel body where its `model` names one |

The game runs the package's `begin` when the mission starts, `enter_<stage>` once when the party enters a stage,
`stage_<stage>` for every member then and for a member who rejoins, and `decided_<topic>` when a vote is decided. Each
stage in config.yml sets the boss bar, a sound cue and its music and ambience. A member who drops out keeps their place
for `rejoin-seconds`. A vote waits only for the members who are here, and a tie goes to whoever joined first.

In `stage_<stage>` and a held spot, each party action acts once for the party, so `storyfact count +1` there counts
one. Anywhere else a party action acts each time a member triggers it, for example in each member's conversation or
`location` objective. A `folder` with a `delay` runs outside the stage's trigger, so there too it acts for every member.
A party action by a spectator is ignored. `storystage` ignores the current stage, `storyscene` is ignored while a scene
plays, and `storyafter` while a timer for the same actions waits.

## Campaigns

A party's play of the mission is a campaign in `bc_story_campaigns`, with its members in `bc_story_campaign_members`.
Entering a stage saves the facts, and the ending is saved before the round ends. A campaign stays unfinished when its
server stops mid-mission, when every member leaves, or when its ending could not be saved. When the waiting lobby's
countdown ends, the first member in join order with an unfinished latest campaign brings the party into it, at the
stage it last entered. The other members belong to that campaign from then on.

The save holds the facts as the party enters the stage, before `stage_<stage>` and `enter_<stage>` run, since those run
again on a resume. Set facts before `storystage`, or they are not saved.

## Chapters

A game may divide its stages into `chapters` in config.yml, in order, each naming the stage it starts `from`:

```yaml
chapters:
  signal: {from: briefing}
  relief:
    from: debrief
    carries: [decision]
    world: relief
    landing: ["-193.5 47 -317.5 0 0"]
    rally: "-193.5 47 -317.5 0 0"
    npcs:
      mara: {at: "-191.5 47 -313.5 180 0"}
```

The package starts a chapter with `begin_<chapter>`, or `begin` where it has no such action, and `storyend` ends it.
Its campaign is stored under `<mission>.<chapter>`, so each chapter resumes and counts as finished on its own. The
current chapter is the fact `chapter`. A mission without `chapters` is one chapter, stored under the mission's name.

Ending a chapter opens the next one in the same round, and the round ends after the last chapter. A party that starts
from the waiting lobby resumes a chapter it left open, or plays the earliest chapter any member has still to finish. A
party that has finished every chapter starts over. `chapter.<chapter>` in messages.yml names a chapter on the loading
screen, where the core adds "Kapitel" and the number. Keep it under about 20 letters, or it runs off a 1280 × 720
window at GUI scale 3.

`carries` lists the facts a chapter takes over from the ending of the one before. They are set before
`begin_<chapter>` runs. A `/story jump` clears them, so a stage that needs one names it in its `facts`.

### A world for each chapter

A chapter without `world` plays in the server's own world, at the `landing`, `rally` and `npcs` of `mission`. A
chapter with `world: <name>` plays in a world of its own and names its own `landing`, `rally` and `npcs`. That world
is a copy of the dimension template `<name>`, a folder with its `region/`, among the game's chapter worlds:
`BLOCKCRAFT_STORY_WORLDS`, or `blockcraft/<game plugin>/worlds/` in the map bundle of the server's own world. It loads
as `story:<name>`, and every stage's `spawn` and cutscene of the chapter is a position in it. A game with enemies sets
the difficulty in `WorldLoadEvent`. The server refuses to start a mission whose chapter world has no template.

The next chapter's world loads while the party plays the chapter before, so at most two are loaded at once. Between
chapters the screen fades to black under the chapter's name for at least `travel.hold-ticks`, and fades in once every
client has loaded the world, or after `travel.ready-timeout-seconds`. Without the pack the members only see the title.

## Debugging

`/story` is for operators and works the same from the console, so RCON scripts and `dev/verify` use it too:

| Command | Does |
| --- | --- |
| `/story` or `/story state [json]` | chapter and its world, stage, facts, the playing scene and its tick, the hold, timers, soundtrack, votes and the campaign with its revision |
| `/story log [count]` | the last story events: facts, stages, actions, lines and answers, scenes, timers, sounds |
| `/story trace` | streams those events into your chat as they happen |
| `/story hud` | the state in the sidebar, updated twice a second |
| `/story jump <stage> [fact=value ...]` | puts the party at a stage with that stage's `facts`; a stage of another chapter, or any stage from the waiting lobby, starts that chapter first, in its world |
| `/story chapter <chapter>` | in the waiting lobby: the next start plays that chapter afresh, whatever the members finished or left open |
| `/story fact <name> [value\|+n\|clear]` | reads or changes a fact |
| `/story run <action> [player]` | runs a package action for the party, or for one member |
| `/story scene <name> [tick]` | previews a cutscene from any tick, to you alone; it starts no actions, keeps the party's music and does not count as seen |
| `/story scene stop` | ends the previews |
| `/story skip` | ends the scene, the hold or the next timer, whichever the party waits on |
| `/story reload` | reads config.yml again: scenes, stages, chapters and soundtrack. `/bq reload` reloads the quest package |

Every event also goes to the server log as `[story] <kind> <text>`, so
`docker logs <story container> | grep '\[story\]'` replays a session.
`dev/verify/verify.py scenario camera --command "story scene arrival"` traces a scene's camera.

## Conversations

[`DialogueHud`](src/main/java/me/blockcraft/story/dialogue/DialogueHud.java) draws a conversation in a panel above the
hotbar: the speaker, up to five lines of text typing out, then up to five numbered answers. A page types out in
`dialogue.typing-ticks`. Sneak shows the rest of a line, turns a page, confirms the highlighted answer or closes a line
without answers. A line without answers also closes `dialogue.linger-seconds` after it has been spoken, or when the
player walks six blocks away. The number keys pick an answer at once and the scroll wheel moves the highlight.

Party members within `dialogue.audience-radius` of the member who talks watch the same panel and hear the same voice.
Only that member answers. A vote stays per member: each casts it in their own conversation.

[`HudConversationIO`](src/main/java/me/blockcraft/story/quest/HudConversationIO.java) is BetonQuest's conversation IO
`blockhud`, the default in the staged `config.yml`, and passes lines and answers to `DialogueHud.say`. Cutscene
subtitles use the same panel.

## Voices, music and ambience

Every spoken line has its own sound event, `story.voice.<key>`, played as its text appears:

| Line | Key | Example |
| --- | --- | --- |
| NPC option in the quest package | `<conversation>.<option>` | `vela.greeting` |
| Cutscene line in `messages.yml` | the message key | `cutscene.intro.2` |

The game's `voices.properties` holds each recording's length in ticks. A line without a recording is only read. A
line without answers stays open until its voice ends, and the server warns at start when a voice outlasts its
cutscene line's `ticks`.

Music is `story.music.<track>` and ambience `story.ambience.<name>`, each on its own channel. The game's
`soundtrack.properties` holds each file's length in ticks, after which the track loops, unless it is listed in
`soundtrack.once`.

## Cutscenes

`cutscenes.scenes` in `config.yml` holds each cutscene, timed in ticks: camera shots, the cast with their walks and
gestures, subtitles with their voices, effects, the `music` it starts and the package `actions` it runs at a tick. They
play on the shared camera in `paper/api`'s scene package, and the story goes on once every member's scene has ended. A
cut further than `far-cut-blocks` dips to black while the chunks around the new camera load.

Gestures are animations of the BetterModel bodies that `resourcepack/RigModels.py` writes. An actor named like one of
the mission's `npcs` plays in that NPC's figure.

A cutscene every member has already seen may be skipped: it ends once they all hold sneak together for half a second.
Each member's finished cutscenes are kept in `bc_story_seen_scenes` as `<mission>.<scene>`.

An `EXPLOSION` with a `radius` removes the blocks around it, fires `BlocksChangedEvent`, and puts them back when the
round ends.
