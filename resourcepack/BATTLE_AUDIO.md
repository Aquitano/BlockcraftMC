# Battle audio

Attribution and licences are in [CREDITS.md](../CREDITS.md), which also ships inside the pack as `credits/CREDITS.md`.

The original source downloads and their SHA-256 checksums are in `audio/battlefront/sources.json`.
Blasters are shortened, pitch-adjusted by weapon, reduced by 4 dB, faded and converted to mono Vorbis.
Music is excerpted, reduced by 6 dB, faded and converted to stereo Vorbis. Its events set `stream: true`.

`uv run --no-project BattleRecordings.py` regenerates these eleven events from checked-in sources with FFmpeg.
`uv run SternenfrontSounds.py` regenerates all Sternenfront effects, including the imported recordings.
Neither command needs a network connection once its Python dependencies are installed.

Music uses Minecraft's Music category, including the cantina tune. The normal Music slider changes its volume
immediately. A value of zero mutes it independently of blasters and other combat effects in the Players category.

Infantry calls use the Voice category and play from the bot's position. `bots.voice` controls range, volume, and
cooldowns. Defaults allow one call every five seconds across all bots, with eighteen seconds between calls from one bot.
Each faction has sixteen original recordings, four variants for each of contact, cover, advance, and support.
The existing event names choose between variants. The German lines live under `bot.voice.kolonien` and
`bot.voice.hegemonie` in Sternenfront's `messages.yml`. The persisted faction keys remain unchanged.
Clone lines address fellow troops; droid support lines describe repairs.

The intro briefings name the Republic and the droid army and are enabled by default. Both recordings fit the
64-tick speech window. The radio click closes after that window. Short intros omit speech when it would be cut off.
Captions use the recorded line from `intro.briefing`, and the scene scope stops audio on skip, disconnect, or cleanup.
An existing operator override of `intro.audio.briefing: false` still disables the briefing.

Objective radio announces the assault's priority post and the last stand. Post capture and loss reports have a
20-second cooldown per faction. Reports during that cooldown are dropped; otherwise the latest report waits for current
speech to finish. Act instructions replace pending post reports. New infantry calls wait until radio speech ends.
`radio` in `config.yml` controls the events, speech, captions, volume, and timing. The timing floors cover the recordings.
Captions identify the post by letter and name, followed by the recorded German line from `radio` in `messages.yml`.
Players in the round receive captions even before the pack loads; speech requires the applied pack.
Scenes exclude their viewers.
Leaving the audience stops that player's owned Voice sounds. Ending the round also clears pending calls.

The speech is generated with ElevenLabs (`eleven_v4`) from four of its premade voices, the only ones a free account
may use through the API: one for every clone soldier, one for the Republic's radio commander, a battle droid voice for
droid infantry, and a cold tactical droid for droid briefings and objective radio. `audio/voices.json` holds each role's
voice ID, its delivery settings, and the FFmpeg filter that gives it its character: a helmet band for the clones, pitch
and a metallic comb for the droids. `audio/intro/sources.json`, `audio/bots/sources.json`, and
`audio/radio/sources.json` assign the roles and record each line's audio tag, take seed, duration, source hash, and
message hash. A line's optional `spoken` text replaces its caption for the voice, to spell out a pronunciation the
model gets wrong, such as `Dro-iden`.
Infantry calls are dry, as they play in the world. Briefings and objective calls also pass through the radio band and the
quiet static bed of `audio/radio-filter.json`, which uses a fixed seed and ends with the voice.
These synthetic lines are original project text. The voices are ElevenLabs' own, not clones of film or game performers.

From the repository root, these commands render the 42 speech OGG files and their sound events from the checked-in WAVs:

```sh
python3 resourcepack/IntroBriefings.py
python3 resourcepack/BotVoices.py
python3 resourcepack/RadioCalls.py
```

They need Python 3, PyYAML, and FFmpeg, and work offline. They reject a changed message until its recording is
replaced. Vorbis encoding is deterministic with the same FFmpeg version.
To record new takes, append `--key-file /path/to/elevenlabs-key`. Lines whose text changed or whose manifest has no
`sha256` are recorded; add `--record all` to record every line. Each line keeps the first of three seeds, counting up
from its manifest seed, whose take fits the speech window once its silence is trimmed. A line with no such take fails
the run and needs shorter text. To replace one take, clear its `sha256` and raise its `seed`. Listen to new takes
before committing them; the run checks only their length.

From the repository root, `./gradlew :resourcepack:generateBattle` regenerates the projector, original faction emblems,
shield grids and firing poses. It generates the base models and firing manifest before running `BattleArt.py`.
The eleven firing variants are registered in `PackModel`, so the normal `:paper:api:packOverrides` generator preserves them.
The generator disables the [client's hand-swap animation](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-4)
on the six blaster carrier materials, so each shot does not lower and raise the weapon. Minecraft applies this flag
to the whole item definition, so vanilla hoes and other pack models on those materials also swap without that animation.
Their models and gameplay properties are unchanged.
